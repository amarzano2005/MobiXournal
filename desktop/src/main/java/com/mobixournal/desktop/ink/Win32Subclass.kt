package com.mobixournal.desktop.ink

import com.sun.jna.CallbackReference
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.win32.StdCallLibrary
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/** Composable Win32 subclassing (`comctl32.dll`), safe alongside JBR `CustomTitleBar`, AWT and IME. */
internal interface Comctl32Subclass : StdCallLibrary {

    fun SetWindowSubclass(
        hwnd: Pointer,
        pfnSubclass: SubclassProc,
        uIdSubclass: Pointer,
        dwRefData: Pointer?,
    ): Boolean

    fun RemoveWindowSubclass(
        hwnd: Pointer,
        pfnSubclass: SubclassProc,
        uIdSubclass: Pointer,
    ): Boolean

    fun DefSubclassProc(
        hwnd: Pointer,
        uMsg: Int,
        wParam: Long,
        lParam: Long,
    ): Pointer?
}

/** `SUBCLASSPROC`: `LRESULT CALLBACK(HWND, UINT, WPARAM, LPARAM, UINT_PTR, DWORD_PTR)`. */
internal fun interface SubclassProc : StdCallLibrary.StdCallCallback {
    fun callback(
        hwnd: Pointer,
        uMsg: Int,
        wParam: Long,
        lParam: Long,
        uIdSubclass: Pointer?,
        dwRefData: Pointer?,
    ): Pointer?
}

/** Win32 messaging, timers, and window-state queries on the HWND-owning thread (`AWT-Windows`). */
internal interface Win32WindowApi : StdCallLibrary {

    fun PostMessageW(hwnd: Pointer, msg: Int, wParam: Long, lParam: Long): Boolean

    fun SetTimer(hwnd: Pointer, nIDEvent: Pointer, uElapse: Int, lpTimerFunc: Pointer?): Pointer?

    fun KillTimer(hwnd: Pointer, uIDEvent: Pointer): Boolean

    fun IsIconic(hwnd: Pointer): Boolean

    fun IsWindow(hwnd: Pointer): Boolean

    companion object {
        const val WM_SIZE = 0x0005
        const val WM_ACTIVATE = 0x0006
        const val WM_DISPLAYCHANGE = 0x007E
        const val WM_NCDESTROY = 0x0082
        const val WM_TIMER = 0x0113
        const val WM_DPICHANGED = 0x02E0
        const val WM_APP = 0x8000

        const val SIZE_MINIMIZED = 1L
        const val WA_INACTIVE = 0L

        /** Private command messages posted to the HWND thread so native tablet APIs stay single-threaded. */
        const val WM_APP_OPEN = WM_APP + 0x41
        const val WM_APP_RECONNECT = WM_APP + 0x42
        const val WM_APP_FOCUS = WM_APP + 0x43
        const val WM_APP_SHUTDOWN = WM_APP + 0x44
        const val WM_APP_UPDATE_AREA = WM_APP + 0x45

        /** High private Win32 timer IDs that cannot collide with AWT's low IDs. */
        const val TIMER_REOPEN = 0x4D58_0001L
        const val TIMER_PRESSURE_REFRESH = 0x4D58_0002L
        const val TIMER_AREA_UPDATE = 0x4D58_0003L
    }
}

/**
 * Installs a composable window hook on [hwnd] and provides thread-safe messaging/timers for it.
 *
 * Uses `comctl32!SetWindowSubclass` when available and falls back to `SetWindowLongPtrW(GWLP_WNDPROC)`
 * if `comctl32` cannot be loaded or refuses the registration. Automatically unhooks on `WM_NCDESTROY`.
 *
 * [onMessage] returns `true` only to consume private `WM_APP_*` messages or private `TIMER_*` ticks;
 * returning `false` forwards the message untouched to the next procedure in the chain.
 */
internal class Win32WindowHook private constructor(
    val hwnd: Pointer,
    private val user32: InkUser32,
    private val windowApi: Win32WindowApi?,
    private val comctl32: Comctl32Subclass?,
    private val subclassId: Pointer?,
    private val onMessage: (hwnd: Pointer, message: Int, wParam: Long, lParam: Long) -> Boolean,
) : AutoCloseable {

    private val closed = AtomicBoolean(false)

    // Strong references prevent GC from collecting the JNA callback trampolines while installed.
    private var subclassCallback: SubclassProc? = null
    private var legacyCallback: InkWindowProcedure? = null
    private var previousWndProc: Pointer? = null

    val usesComctl32: Boolean get() = comctl32 != null && subclassId != null

    /** Post a message to the HWND thread (`AWT-Windows`); safe to call from any thread. */
    fun post(msg: Int, wParam: Long = 0L, lParam: Long = 0L): Boolean {
        val api = windowApi ?: return false
        if (closed.get()) return false
        return runCatching { api.PostMessageW(hwnd, msg, wParam, lParam) }.getOrDefault(false)
    }

    /** Schedule a Win32 timer on [hwnd]; must be called from the HWND thread (`AWT-Windows`). */
    fun setTimer(timerId: Long, delayMs: Int): Boolean {
        val api = windowApi ?: return false
        if (closed.get()) return false
        return runCatching {
            api.SetTimer(hwnd, Pointer.createConstant(timerId), delayMs.coerceAtLeast(1), null) != null
        }.getOrDefault(false)
    }

    /** Cancel a Win32 timer on [hwnd]; safe if already stopped. */
    fun killTimer(timerId: Long) {
        val api = windowApi ?: return
        runCatching { api.KillTimer(hwnd, Pointer.createConstant(timerId)) }
    }

    /** True when the window is currently minimized (`IsIconic`). */
    fun isMinimized(): Boolean {
        val api = windowApi ?: return false
        return runCatching { api.IsIconic(hwnd) }.getOrDefault(false)
    }

    /** True when Windows still reports [hwnd] as a live window handle. */
    fun isAlive(): Boolean {
        val api = windowApi ?: return !closed.get()
        return !closed.get() && runCatching { api.IsWindow(hwnd) }.getOrDefault(false)
    }

    private fun handleSubclass(
        target: Pointer,
        message: Int,
        wParam: Long,
        lParam: Long,
    ): Pointer? {
        if (message == Win32WindowApi.WM_NCDESTROY) {
            removeHook()
            return comctl32?.DefSubclassProc(target, message, wParam, lParam)
        }
        val consumed = runCatching { onMessage(target, message, wParam, lParam) }.getOrDefault(false)
        if (consumed) return Pointer.NULL
        return comctl32?.DefSubclassProc(target, message, wParam, lParam)
    }

    private fun handleLegacy(
        target: Pointer,
        message: Int,
        wParam: Long,
        lParam: Long,
    ): Pointer? {
        val prev = previousWndProc ?: return null
        if (message == Win32WindowApi.WM_NCDESTROY) {
            removeHook()
            return user32.CallWindowProcW(prev, target, message, wParam, lParam)
        }
        val consumed = runCatching { onMessage(target, message, wParam, lParam) }.getOrDefault(false)
        if (consumed) return Pointer.NULL
        return user32.CallWindowProcW(prev, target, message, wParam, lParam)
    }

    private fun removeHook() {
        if (!closed.compareAndSet(false, true)) return
        val ctl = comctl32
        val id = subclassId
        val sub = subclassCallback
        if (ctl != null && id != null && sub != null) {
            runCatching { ctl.RemoveWindowSubclass(hwnd, sub, id) }
            subclassCallback = null
            return
        }
        val prev = previousWndProc
        if (prev != null) {
            runCatching { user32.SetWindowLongPtrW(hwnd, InkUser32.GWLP_WNDPROC, prev) }
            previousWndProc = null
            legacyCallback = null
        }
    }

    override fun close() {
        windowApi?.let { api ->
            runCatching { api.KillTimer(hwnd, Pointer.createConstant(Win32WindowApi.TIMER_REOPEN)) }
            runCatching { api.KillTimer(hwnd, Pointer.createConstant(Win32WindowApi.TIMER_PRESSURE_REFRESH)) }
            runCatching { api.KillTimer(hwnd, Pointer.createConstant(Win32WindowApi.TIMER_AREA_UPDATE)) }
        }
        removeHook()
    }

    companion object {
        private val nextSubclassId = AtomicLong(0x4D58_1000L)

        fun install(
            hwnd: Pointer,
            user32: InkUser32,
            log: (String) -> Unit,
            onMessage: (hwnd: Pointer, message: Int, wParam: Long, lParam: Long) -> Boolean,
        ): Win32WindowHook? {
            val windowApi = runCatching {
                Native.load("user32", Win32WindowApi::class.java) as Win32WindowApi
            }.getOrNull()
            val comctl32 = runCatching {
                Native.load("comctl32", Comctl32Subclass::class.java) as Comctl32Subclass
            }.getOrNull()
            if (comctl32 != null) {
                val id = Pointer.createConstant(nextSubclassId.incrementAndGet())
                val hook = Win32WindowHook(hwnd, user32, windowApi, comctl32, id, onMessage)
                val proc = SubclassProc { target, msg, wParam, lParam, _, _ ->
                    hook.handleSubclass(target, msg, wParam, lParam)
                }
                hook.subclassCallback = proc
                val ok = runCatching { comctl32.SetWindowSubclass(hwnd, proc, id, null) }.getOrDefault(false)
                if (ok) {
                    log("ink: window subclass installed (comctl32)")
                    return hook
                }
                log("ink: SetWindowSubclass refused (${Native.getLastError()}), falling back to GWLP_WNDPROC")
            }
            val hook = Win32WindowHook(hwnd, user32, windowApi, null, null, onMessage)
            val proc = InkWindowProcedure { target, msg, wParam, lParam ->
                hook.handleLegacy(target, msg, wParam, lParam)
            }
            hook.legacyCallback = proc
            val previous = user32.SetWindowLongPtrW(
                hwnd,
                InkUser32.GWLP_WNDPROC,
                CallbackReference.getFunctionPointer(proc),
            )
            if (previous == null && Native.getLastError() != 0) {
                log("ink: SetWindowLongPtrW refused (${Native.getLastError()})")
                return null
            }
            hook.previousWndProc = previous
            log("ink: window procedure installed (GWLP_WNDPROC fallback)")
            return hook
        }
    }
}
