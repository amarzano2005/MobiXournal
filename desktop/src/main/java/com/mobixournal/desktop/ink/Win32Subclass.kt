package com.mobixournal.desktop.ink

import com.sun.jna.CallbackReference
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.win32.StdCallLibrary
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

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

/** `GETMSGPROC`: `LRESULT CALLBACK(int nCode, WPARAM wParam, LPARAM lParam)`. */
internal fun interface GetMessageHookProc : StdCallLibrary.StdCallCallback {
    fun callback(nCode: Int, wParam: Long, lParam: Long): Pointer?
}

/** Kernel32 thread-ID query used to ensure `SetWindowSubclass` runs on the HWND-owning thread. */
internal interface Win32KernelApi : StdCallLibrary {
    fun GetCurrentThreadId(): Int

    fun GetCurrentProcessId(): Int
}

/** Win32 messaging, timers, and window-state queries on the HWND-owning thread (`AWT-Windows`). */
internal interface Win32WindowApi : StdCallLibrary {

    fun PostMessageW(hwnd: Pointer, msg: Int, wParam: Long, lParam: Long): Boolean

    fun SetTimer(hwnd: Pointer, nIDEvent: Pointer, uElapse: Int, lpTimerFunc: Pointer?): Pointer?

    fun KillTimer(hwnd: Pointer, uIDEvent: Pointer): Boolean

    fun IsIconic(hwnd: Pointer): Boolean

    fun IsWindow(hwnd: Pointer): Boolean

    fun GetForegroundWindow(): Pointer?

    fun GetWindowThreadProcessId(hwnd: Pointer, processId: Pointer?): Int

    fun SetWindowsHookExW(idHook: Int, lpfn: GetMessageHookProc, hmod: Pointer?, dwThreadId: Int): Pointer?

    fun UnhookWindowsHookEx(hhk: Pointer): Boolean

    fun CallNextHookEx(hhk: Pointer?, nCode: Int, wParam: Long, lParam: Long): Pointer?

    companion object {
        const val WH_GETMESSAGE = 3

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
        const val WM_APP_INSTALL_SUBCLASS = WM_APP + 0x40
        const val WM_APP_OPEN = WM_APP + 0x41
        const val WM_APP_RECONNECT = WM_APP + 0x42
        const val WM_APP_FOCUS = WM_APP + 0x43
        const val WM_APP_SHUTDOWN = WM_APP + 0x44
        const val WM_APP_UPDATE_AREA = WM_APP + 0x45
        const val WM_APP_REMOVE_SUBCLASS = WM_APP + 0x46

        /** High private Win32 timer IDs that cannot collide with AWT's low IDs. */
        const val TIMER_REOPEN = 0x4D58_0001L
        const val TIMER_SIGNATURE_SETTLE = 0x4D58_0002L
        const val TIMER_AREA_UPDATE = 0x4D58_0003L
    }
}

/**
 * Installs a composable window hook on [hwnd] and provides thread-safe messaging/timers for it.
 *
 * Uses `comctl32!SetWindowSubclass` when available (bootstrapping onto the HWND-owning thread via a
 * one-shot `WH_GETMESSAGE` hook when installed cross-thread) and falls back to
 * `SetWindowLongPtrW(GWLP_WNDPROC)` if `comctl32` cannot be loaded or refuses the registration.
 * Automatically unhooks on `WM_NCDESTROY`.
 *
 * [onMessage] returns `true` only to consume private `WM_APP_*` messages or private `TIMER_*` ticks;
 * returning `false` forwards the message untouched to the next procedure in the chain.
 */
internal class Win32WindowHook private constructor(
    val hwnd: Pointer,
    private val user32: InkUser32,
    private val windowApi: Win32WindowApi?,
    private val kernelApi: Win32KernelApi?,
    private val windowThreadId: Int,
    private val comctl32: Comctl32Subclass?,
    private val subclassId: Pointer?,
    private val onMessage: (hwnd: Pointer, message: Int, wParam: Long, lParam: Long) -> Boolean,
) : AutoCloseable {

    private val closed = AtomicBoolean(false)
    private val unhookedLatch = CountDownLatch(1)

    // Strong references prevent GC from collecting the JNA callback trampolines while installed.
    private var subclassCallback: SubclassProc? = null
    private var legacyCallback: InkWindowProcedure? = null
    private var bootstrapCallback: GetMessageHookProc? = null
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

    /** True when this HWND is the active foreground window (`GetForegroundWindow`). */
    fun isForeground(): Boolean {
        val api = windowApi ?: return false
        val fg = runCatching { api.GetForegroundWindow() }.getOrNull() ?: return false
        return Pointer.nativeValue(fg) == Pointer.nativeValue(hwnd)
    }

    /** True when [otherHwnd] belongs to this same JVM process (e.g. an in-process Compose popup). */
    fun isSameProcessWindow(otherHwnd: Long): Boolean {
        if (otherHwnd == 0L) return false
        val wApi = windowApi ?: return false
        val kApi = kernelApi ?: return false
        val pidRef = com.sun.jna.ptr.IntByReference(0)
        runCatching { wApi.GetWindowThreadProcessId(Pointer.createConstant(otherHwnd), pidRef.pointer) }
        return pidRef.value != 0 && pidRef.value == runCatching { kApi.GetCurrentProcessId() }.getOrDefault(-1)
    }

    /** True when Windows still reports [hwnd] as a live window handle. */
    fun isAlive(): Boolean {
        val api = windowApi ?: return !closed.get()
        return !closed.get() && runCatching { api.IsWindow(hwnd) }.getOrDefault(false)
    }

    private fun isOnOwnerThread(): Boolean =
        windowThreadId == 0 || kernelApi == null || kernelApi.GetCurrentThreadId() == windowThreadId

    private fun killPrivateTimers() {
        val api = windowApi ?: return
        runCatching { api.KillTimer(hwnd, Pointer.createConstant(Win32WindowApi.TIMER_REOPEN)) }
        runCatching { api.KillTimer(hwnd, Pointer.createConstant(Win32WindowApi.TIMER_SIGNATURE_SETTLE)) }
        runCatching { api.KillTimer(hwnd, Pointer.createConstant(Win32WindowApi.TIMER_AREA_UPDATE)) }
    }

    private fun handleSubclass(
        target: Pointer,
        message: Int,
        wParam: Long,
        lParam: Long,
    ): Pointer? {
        if (message == Win32WindowApi.WM_APP_INSTALL_SUBCLASS) {
            return Pointer.NULL
        }
        if (message == Win32WindowApi.WM_APP_REMOVE_SUBCLASS) {
            killPrivateTimers()
            removeHookOnHwnd()
            return Pointer.NULL
        }
        if (message == Win32WindowApi.WM_NCDESTROY) {
            removeHookOnHwnd()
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
            removeHookOnHwnd()
            return user32.CallWindowProcW(prev, target, message, wParam, lParam)
        }
        val consumed = runCatching { onMessage(target, message, wParam, lParam) }.getOrDefault(false)
        if (consumed) return Pointer.NULL
        return user32.CallWindowProcW(prev, target, message, wParam, lParam)
    }

    private fun removeHookOnHwnd() {
        if (!closed.compareAndSet(false, true)) return
        try {
            val ctl = comctl32
            val id = subclassId
            val sub = subclassCallback
            if (ctl != null && id != null && sub != null) {
                runCatching { ctl.RemoveWindowSubclass(hwnd, sub, id) }
                subclassCallback = null
                bootstrapCallback = null
                return
            }
            val prev = previousWndProc
            if (prev != null) {
                runCatching { user32.SetWindowLongPtrW(hwnd, InkUser32.GWLP_WNDPROC, prev) }
                previousWndProc = null
                legacyCallback = null
                bootstrapCallback = null
            }
        } finally {
            unhookedLatch.countDown()
        }
    }

    override fun close() {
        if (usesComctl32 && !isOnOwnerThread() && isAlive() && !closed.get()) {
            val posted = post(Win32WindowApi.WM_APP_REMOVE_SUBCLASS)
            if (posted && runCatching { unhookedLatch.await(UNHOOK_TIMEOUT_MS, TimeUnit.MILLISECONDS) }.getOrDefault(false)) {
                return
            }
        }
        killPrivateTimers()
        removeHookOnHwnd()
    }

    companion object {
        private val nextSubclassId = AtomicLong(0x4D58_1000L)
        private const val BOOTSTRAP_TIMEOUT_MS = 500L
        private const val UNHOOK_TIMEOUT_MS = 300L

        fun install(
            hwnd: Pointer,
            user32: InkUser32,
            log: (String) -> Unit,
            onMessage: (hwnd: Pointer, message: Int, wParam: Long, lParam: Long) -> Boolean,
        ): Win32WindowHook? {
            val windowApi = runCatching {
                Native.load("user32", Win32WindowApi::class.java) as Win32WindowApi
            }.getOrNull()
            val kernelApi = runCatching {
                Native.load("kernel32", Win32KernelApi::class.java) as Win32KernelApi
            }.getOrNull()
            val comctl32 = runCatching {
                Native.load("comctl32", Comctl32Subclass::class.java) as Comctl32Subclass
            }.getOrNull()
            return installWith(hwnd, user32, windowApi, kernelApi, comctl32, log, onMessage)
        }

        internal fun installWith(
            hwnd: Pointer,
            user32: InkUser32,
            windowApi: Win32WindowApi?,
            kernelApi: Win32KernelApi?,
            comctl32: Comctl32Subclass?,
            log: (String) -> Unit,
            onMessage: (hwnd: Pointer, message: Int, wParam: Long, lParam: Long) -> Boolean,
        ): Win32WindowHook? {
            val windowTid = windowApi?.let {
                runCatching { it.GetWindowThreadProcessId(hwnd, null) }.getOrDefault(0)
            } ?: 0
            val currentTid = kernelApi?.let {
                runCatching { it.GetCurrentThreadId() }.getOrDefault(0)
            } ?: 0
            if (comctl32 != null) {
                val installed = installComctl32(
                    hwnd, user32, windowApi, kernelApi, windowTid, currentTid, comctl32, log, onMessage,
                )
                if (installed != null) return installed
            }
            return installLegacy(hwnd, user32, windowApi, kernelApi, windowTid, log, onMessage)
        }

        private fun installComctl32(
            hwnd: Pointer,
            user32: InkUser32,
            windowApi: Win32WindowApi?,
            kernelApi: Win32KernelApi?,
            windowTid: Int,
            currentTid: Int,
            comctl32: Comctl32Subclass,
            log: (String) -> Unit,
            onMessage: (hwnd: Pointer, message: Int, wParam: Long, lParam: Long) -> Boolean,
        ): Win32WindowHook? {
            val id = Pointer.createConstant(nextSubclassId.incrementAndGet())
            val hook = Win32WindowHook(hwnd, user32, windowApi, kernelApi, windowTid, comctl32, id, onMessage)
            val proc = SubclassProc { target, msg, wParam, lParam, _, _ ->
                hook.handleSubclass(target, msg, wParam, lParam)
            }
            hook.subclassCallback = proc
            if (windowTid == 0 || currentTid == windowTid || windowApi == null) {
                val result = runCatching { comctl32.SetWindowSubclass(hwnd, proc, id, null) }
                if (result.getOrDefault(false)) {
                    log("ink: window subclass installed (comctl32)")
                    return hook
                }
                val reason = result.exceptionOrNull()?.message ?: "err=${Native.getLastError()}"
                log("ink: SetWindowSubclass refused ($reason), falling back to GWLP_WNDPROC")
                return null
            }
            return installComctl32CrossThread(hook, hwnd, windowApi, windowTid, comctl32, proc, id, log)
        }

        private fun installComctl32CrossThread(
            hook: Win32WindowHook,
            hwnd: Pointer,
            windowApi: Win32WindowApi,
            windowTid: Int,
            comctl32: Comctl32Subclass,
            proc: SubclassProc,
            id: Pointer,
            log: (String) -> Unit,
        ): Win32WindowHook? {
            val bootstrapped = AtomicBoolean(false)
            val unhooked = AtomicBoolean(false)
            val hookHandle = AtomicReference<Pointer?>(null)
            val installed = AtomicBoolean(false)
            val failureReason = AtomicReference<String?>(null)
            val ready = CountDownLatch(1)

            fun unhookOnce() {
                val handle = hookHandle.get() ?: return
                if (unhooked.compareAndSet(false, true)) {
                    runCatching { windowApi.UnhookWindowsHookEx(handle) }
                }
            }

            val bootstrapProc = GetMessageHookProc { nCode, wParam, lParam ->
                if (nCode >= 0 && bootstrapped.compareAndSet(false, true)) {
                    val result = runCatching { comctl32.SetWindowSubclass(hwnd, proc, id, null) }
                    if (result.getOrDefault(false)) {
                        installed.set(true)
                    } else {
                        failureReason.set(result.exceptionOrNull()?.message ?: "err=${Native.getLastError()}")
                    }
                    ready.countDown()
                }
                unhookOnce()
                windowApi.CallNextHookEx(null, nCode, wParam, lParam)
            }
            // Pin callback before registering so GC cannot collect the trampoline while WH_GETMESSAGE unwinds.
            hook.bootstrapCallback = bootstrapProc
            val hHook = runCatching {
                windowApi.SetWindowsHookExW(Win32WindowApi.WH_GETMESSAGE, bootstrapProc, null, windowTid)
            }.getOrNull()
            if (hHook == null) {
                log("ink: SetWindowsHookExW failed (err=${Native.getLastError()}), falling back to GWLP_WNDPROC")
                return null
            }
            hookHandle.set(hHook)
            if (bootstrapped.get()) {
                unhookOnce()
            } else {
                runCatching { windowApi.PostMessageW(hwnd, Win32WindowApi.WM_APP_INSTALL_SUBCLASS, 0L, 0L) }
            }
            val completed = runCatching { ready.await(BOOTSTRAP_TIMEOUT_MS, TimeUnit.MILLISECONDS) }.getOrDefault(false)
            unhookOnce()
            if (completed && installed.get()) {
                log("ink: window subclass installed (comctl32)")
                return hook
            }
            val reason = if (!completed) "timeout" else (failureReason.get() ?: "unknown")
            log("ink: SetWindowSubclass refused ($reason), falling back to GWLP_WNDPROC")
            return null
        }

        private fun installLegacy(
            hwnd: Pointer,
            user32: InkUser32,
            windowApi: Win32WindowApi?,
            kernelApi: Win32KernelApi?,
            windowTid: Int,
            log: (String) -> Unit,
            onMessage: (hwnd: Pointer, message: Int, wParam: Long, lParam: Long) -> Boolean,
        ): Win32WindowHook? {
            val hook = Win32WindowHook(hwnd, user32, windowApi, kernelApi, windowTid, null, null, onMessage)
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
