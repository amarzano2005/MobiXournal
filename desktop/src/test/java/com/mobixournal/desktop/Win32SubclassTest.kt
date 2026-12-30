package com.mobixournal.desktop

import com.mobixournal.desktop.ink.Comctl32Subclass
import com.mobixournal.desktop.ink.GetMessageHookProc
import com.mobixournal.desktop.ink.InkPoint
import com.mobixournal.desktop.ink.InkRect
import com.mobixournal.desktop.ink.InkUser32
import com.mobixournal.desktop.ink.PenPointerInfo
import com.mobixournal.desktop.ink.SubclassProc
import com.mobixournal.desktop.ink.Win32KernelApi
import com.mobixournal.desktop.ink.Win32WindowApi
import com.mobixournal.desktop.ink.Win32WindowHook
import com.sun.jna.Pointer
import com.sun.jna.ptr.IntByReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

/**
 * Pure JVM tests for [Win32WindowHook]: same-thread `SetWindowSubclass`, cross-thread
 * `WH_GETMESSAGE` bootstrap onto the HWND-owning thread, cross-thread teardown, and
 * `GWLP_WNDPROC` fallback.
 */
class Win32SubclassTest {

    private class FakeUser32 : InkUser32 {
        val setWindowLongCalls = AtomicInteger(0)
        val previousWndProc = Pointer.createConstant(0x5555L)

        override fun GetPointerType(pointerId: Int, type: IntByReference): Boolean = false
        override fun GetPointerPenInfo(pointerId: Int, info: PenPointerInfo): Boolean = false
        override fun GetPointerPenInfoHistory(pointerId: Int, entriesCount: IntByReference, penInfo: Pointer?): Boolean = false
        override fun SetWindowLongPtrW(hwnd: Pointer, index: Int, value: Pointer): Pointer? {
            setWindowLongCalls.incrementAndGet()
            return previousWndProc
        }
        override fun CallWindowProcW(previous: Pointer, hwnd: Pointer, message: Int, wParam: Long, lParam: Long): Pointer =
            Pointer.NULL
        override fun GetMessageExtraInfo(): Pointer? = null
        override fun ScreenToClient(hwnd: Pointer, point: InkPoint): Boolean = false
        override fun GetClientRect(hwnd: Pointer, rect: InkRect): Boolean = false
        override fun GetSystemMetrics(index: Int): Int = 0
        override fun IsIconic(hwnd: Pointer): Boolean = false
    }

    private class FakeComctl32(
        private val currentTid: () -> Int,
        private val accept: (tid: Int) -> Boolean = { true },
    ) : Comctl32Subclass {
        val setCalls = CopyOnWriteArrayList<Int>()
        val removeCalls = CopyOnWriteArrayList<Int>()
        val defCalls = CopyOnWriteArrayList<Int>()
        var installedProc: SubclassProc? = null
        var installedId: Pointer? = null

        override fun SetWindowSubclass(hwnd: Pointer, pfnSubclass: SubclassProc, uIdSubclass: Pointer, dwRefData: Pointer?): Boolean {
            val tid = currentTid()
            setCalls += tid
            if (!accept(tid)) return false
            installedProc = pfnSubclass
            installedId = uIdSubclass
            return true
        }

        override fun RemoveWindowSubclass(hwnd: Pointer, pfnSubclass: SubclassProc, uIdSubclass: Pointer): Boolean {
            removeCalls += currentTid()
            return true
        }

        override fun DefSubclassProc(hwnd: Pointer, uMsg: Int, wParam: Long, lParam: Long): Pointer? {
            defCalls += uMsg
            return Pointer.NULL
        }
    }

    private class FakeWindowApi(
        private val windowTid: Int,
        private val hookReturnsNull: Boolean = false,
        private val onHookInstalled: ((GetMessageHookProc, Int) -> Unit)? = null,
        private val onPost: ((Int) -> Unit)? = null,
    ) : Win32WindowApi {
        val hookInstalls = CopyOnWriteArrayList<Pair<Int, Int>>()
        val unhookCalls = AtomicInteger(0)
        val postedMessages = CopyOnWriteArrayList<Int>()
        val killedTimers = CopyOnWriteArrayList<Long>()
        val hookHandle: Pointer = Pointer.createConstant(0x7777L)
        var lastHookProc: GetMessageHookProc? = null

        override fun PostMessageW(hwnd: Pointer, msg: Int, wParam: Long, lParam: Long): Boolean {
            postedMessages += msg
            onPost?.invoke(msg)
            return true
        }

        override fun SetTimer(hwnd: Pointer, nIDEvent: Pointer, uElapse: Int, lpTimerFunc: Pointer?): Pointer? =
            nIDEvent

        override fun KillTimer(hwnd: Pointer, uIDEvent: Pointer): Boolean {
            killedTimers += Pointer.nativeValue(uIDEvent)
            return true
        }

        override fun IsIconic(hwnd: Pointer): Boolean = false
        override fun IsWindow(hwnd: Pointer): Boolean = true
        override fun GetForegroundWindow(): Pointer? = null
        override fun GetWindowThreadProcessId(hwnd: Pointer, processId: Pointer?): Int = windowTid

        override fun SetWindowsHookExW(idHook: Int, lpfn: GetMessageHookProc, hmod: Pointer?, dwThreadId: Int): Pointer? {
            hookInstalls += idHook to dwThreadId
            if (hookReturnsNull) return null
            lastHookProc = lpfn
            onHookInstalled?.invoke(lpfn, dwThreadId)
            return hookHandle
        }

        override fun UnhookWindowsHookEx(hhk: Pointer): Boolean {
            unhookCalls.incrementAndGet()
            return true
        }

        override fun CallNextHookEx(hhk: Pointer?, nCode: Int, wParam: Long, lParam: Long): Pointer? = Pointer.NULL
    }

    private val testHwnd = Pointer.createConstant(0x1234L)

    private fun kernelApiOf(currentTid: () -> Int): Win32KernelApi = object : Win32KernelApi {
        override fun GetCurrentThreadId(): Int = currentTid()

        override fun GetCurrentProcessId(): Int = 1000
    }

    @Test
    fun sameThreadInstallsAndClosesComctl32Directly() {
        val tid = ThreadLocal.withInitial { 42 }
        val user32 = FakeUser32()
        val kernel = kernelApiOf { tid.get() }
        val comctl = FakeComctl32(tid::get)
        val windowApi = FakeWindowApi(windowTid = 42)
        val seen = CopyOnWriteArrayList<Int>()
        val logs = CopyOnWriteArrayList<String>()

        val hook = Win32WindowHook.installWith(testHwnd, user32, windowApi, kernel, comctl, logs::add) { _, msg, _, _ ->
            seen += msg
            false
        }

        assertNotNull(hook)
        assertTrue(hook!!.usesComctl32)
        assertEquals(listOf(42), comctl.setCalls)
        assertTrue(windowApi.hookInstalls.isEmpty())
        assertEquals(0, user32.setWindowLongCalls.get())
        assertTrue(logs.any { it.contains("window subclass installed (comctl32)") })

        comctl.installedProc!!.callback(testHwnd, 0x020A, 0L, 0L, comctl.installedId, null)
        assertEquals(listOf(0x020A), seen)
        assertEquals(listOf(0x020A), comctl.defCalls)

        hook.close()
        assertEquals(listOf(42), comctl.removeCalls)
        assertTrue(windowApi.postedMessages.isEmpty())
    }

    @Test
    fun crossThreadBootstrapsViaWhGetMessageAndConsumesBootstrapMessage() {
        val tid = ThreadLocal.withInitial { 10 }
        val user32 = FakeUser32()
        val kernel = kernelApiOf { tid.get() }
        val comctl = FakeComctl32(currentTid = tid::get, accept = { it == 99 })
        lateinit var windowApi: FakeWindowApi
        windowApi = FakeWindowApi(
            windowTid = 99,
            onPost = { msg ->
                if (msg == Win32WindowApi.WM_APP_INSTALL_SUBCLASS) {
                    Thread {
                        tid.set(99)
                        windowApi.lastHookProc?.callback(0, 1L, 0L)
                    }.start()
                }
            },
        )
        val seen = CopyOnWriteArrayList<Int>()
        val logs = CopyOnWriteArrayList<String>()

        val hook = Win32WindowHook.installWith(testHwnd, user32, windowApi, kernel, comctl, logs::add) { _, msg, _, _ ->
            seen += msg
            false
        }

        assertNotNull(hook)
        assertTrue(hook!!.usesComctl32)
        assertEquals(listOf(Win32WindowApi.WH_GETMESSAGE to 99), windowApi.hookInstalls)
        assertEquals(listOf(Win32WindowApi.WM_APP_INSTALL_SUBCLASS), windowApi.postedMessages)
        assertEquals(listOf(99), comctl.setCalls)
        assertTrue(windowApi.unhookCalls.get() >= 1)
        assertEquals(0, user32.setWindowLongCalls.get())
        assertTrue(logs.any { it.contains("window subclass installed (comctl32)") })

        val result = comctl.installedProc!!.callback(
            testHwnd,
            Win32WindowApi.WM_APP_INSTALL_SUBCLASS,
            0L,
            0L,
            comctl.installedId,
            null,
        )
        assertNull(result)
        assertTrue(seen.isEmpty())
        assertTrue(comctl.defCalls.isEmpty())
    }

    @Test
    fun crossThreadClosePostsRemoveMessageToOwnerThread() {
        val tid = ThreadLocal.withInitial { 10 }
        val user32 = FakeUser32()
        val kernel = kernelApiOf { tid.get() }
        val comctl = FakeComctl32(currentTid = tid::get, accept = { it == 99 })
        lateinit var windowApi: FakeWindowApi
        windowApi = FakeWindowApi(
            windowTid = 99,
            onPost = { msg ->
                if (msg == Win32WindowApi.WM_APP_INSTALL_SUBCLASS) {
                    Thread {
                        tid.set(99)
                        windowApi.lastHookProc?.callback(0, 1L, 0L)
                    }.start()
                } else if (msg == Win32WindowApi.WM_APP_REMOVE_SUBCLASS) {
                    Thread {
                        tid.set(99)
                        comctl.installedProc?.callback(testHwnd, msg, 0L, 0L, comctl.installedId, null)
                    }.start()
                }
            },
        )
        val hook = Win32WindowHook.installWith(testHwnd, user32, windowApi, kernel, comctl, {}) { _, _, _, _ -> false }!!

        hook.close()

        assertTrue(windowApi.postedMessages.contains(Win32WindowApi.WM_APP_REMOVE_SUBCLASS))
        assertEquals(listOf(99), comctl.removeCalls)
        assertTrue(windowApi.killedTimers.contains(Win32WindowApi.TIMER_REOPEN))
    }

    @Test
    fun hookRegistrationFailureFallsBackToLegacyWndProc() {
        val tid = ThreadLocal.withInitial { 10 }
        val user32 = FakeUser32()
        val kernel = kernelApiOf { tid.get() }
        val comctl = FakeComctl32(currentTid = tid::get)
        val windowApi = FakeWindowApi(windowTid = 99, hookReturnsNull = true)
        val logs = CopyOnWriteArrayList<String>()

        val hook = Win32WindowHook.installWith(testHwnd, user32, windowApi, kernel, comctl, logs::add) { _, _, _, _ -> false }

        assertNotNull(hook)
        assertFalse(hook!!.usesComctl32)
        assertEquals(1, user32.setWindowLongCalls.get())
        assertTrue(logs.any { it.contains("falling back to GWLP_WNDPROC") })
        assertTrue(logs.any { it.contains("GWLP_WNDPROC fallback") })
        hook.close()
        assertEquals(2, user32.setWindowLongCalls.get())
    }

    @Test
    fun rejectedSetWindowSubclassFallsBackToLegacyWndProc() {
        val tid = ThreadLocal.withInitial { 10 }
        val user32 = FakeUser32()
        val kernel = kernelApiOf { tid.get() }
        val comctl = FakeComctl32(currentTid = tid::get, accept = { false })
        lateinit var windowApi: FakeWindowApi
        windowApi = FakeWindowApi(
            windowTid = 99,
            onPost = { msg ->
                if (msg == Win32WindowApi.WM_APP_INSTALL_SUBCLASS) {
                    Thread {
                        tid.set(99)
                        windowApi.lastHookProc?.callback(0, 1L, 0L)
                    }.start()
                }
            },
        )
        val logs = CopyOnWriteArrayList<String>()

        val hook = Win32WindowHook.installWith(testHwnd, user32, windowApi, kernel, comctl, logs::add) { _, _, _, _ -> false }

        assertNotNull(hook)
        assertFalse(hook!!.usesComctl32)
        assertEquals(1, user32.setWindowLongCalls.get())
        assertTrue(logs.any { it.contains("SetWindowSubclass refused") })
        assertTrue(logs.any { it.contains("GWLP_WNDPROC fallback") })
        hook.close()
    }
}
