package com.mobixournal.desktop.ink

import com.sun.jna.CallbackReference
import com.sun.jna.Function
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.WString
import com.sun.jna.ptr.IntByReference
import com.sun.jna.ptr.PointerByReference
import com.sun.jna.win32.StdCallLibrary
import java.awt.Window
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * **The Windows wheel dial** — a rotary control read through the WinRT `RadialController`, which is the
 * only documented way a desktop app gets a dial's rotation.
 *
 * The second measurement of `desktop-tablet-dial-spike` is why this file is COM and not a message
 * handler: turning the dial produced **nothing at all** in the probe — no wheel, no scroll, no key — and
 * the Win32 pointer types have no dial in them (`PT_POINTER`, `PT_TOUCH`, `PT_PEN`, `PT_MOUSE`,
 * `PT_TOUCHPAD`, and that is the list). A dial is a *wheel* device, and Windows hands it to the app as a
 * `RadialController`, bound to a window by `IRadialControllerInterop::CreateForWindow`. Rotation then
 * arrives as a `RotationChanged` event carrying `RotationDeltaInDegrees` — in degrees, which
 * `DialNotchAccumulator` folds into whole notches of the wheel's own zoom step.
 *
 * Everything here is called **by vtable slot**, because a JVM has no C++ headers: the slot numbers and
 * the two GUIDs this file needs are copied from the SDK's generated
 * `windows.ui.input.h` (10.0.16299.0) and named in the constants below, so a reader can check each one
 * against its declaration instead of trusting a black box.
 *
 * Two Windows behaviours shape the design:
 *  - a custom tool must be **added to the dial's menu and selected** before the app receives rotation
 *    at all (while a built-in tool such as Volume is active, the system is the one handling the dial),
 *    so [open] appends a MobiXournal item and selects it — the reader who turns the dial and sees the
 *    window zoom has not had to find it in the menu first;
 *  - event delegates implement `IUnknown` followed immediately by `Invoke`. They do not implement
 *    `IInspectable`: accepting that IID with the same pointer would give callers the wrong vtable.
 *
 * No dial attached is the normal case: [open] answers `null` after logging which step said so, and the
 * window keeps the wheel and the keyboard. Nothing here is ever an exception to the user.
 */
internal interface CombaseLibrary : StdCallLibrary {

    fun RoInitialize(initType: Int): Int

    fun RoUninitialize()

    fun RoGetActivationFactory(classId: Pointer, iid: Pointer, factory: PointerByReference): Int

    fun WindowsCreateString(source: WString, length: Int, out: PointerByReference): Int

    fun WindowsGetStringRawBuffer(string: Pointer, length: IntByReference?): Pointer?

    fun WindowsDeleteString(string: Pointer): Int
}

/**
 * A GUID as the sixteen bytes `REFIID` wants: `Data1`–`Data3` little-endian, `Data4` as written.
 *
 * The literals in [TabletDial] are the SDK's own, so this parse is what makes them bytes — and
 * `TabletDialTest` checks it against a known GUID rather than trusting the byte order to luck.
 */
internal fun comGuid(text: String): Memory {
    val hex = text.replace("-", "")
    require(hex.length == 32) { "a GUID is 32 hex digits, not '$text'" }
    val bytes = ByteArray(16)
    fun byteAt(index: Int): Byte = hex.substring(index * 2, index * 2 + 2).toInt(16).toByte()
    for (i in 0..3) bytes[i] = byteAt(3 - i)
    for (i in 0..1) bytes[4 + i] = byteAt(5 - i)
    for (i in 0..1) bytes[6 + i] = byteAt(7 - i)
    for (i in 8..15) bytes[i] = byteAt(i)
    return Memory(16).also { it.write(0, bytes, 0, 16) }
}

// Slots: 0–5 are IUnknown and IInspectable on every WinRT interface, so a member's slot is its position
// among the interface's own methods, counted from 6 in declaration order.
internal const val SLOT_RELEASE = 2
private const val SLOT_CREATE_FOR_WINDOW = 6 // IRadialControllerInterop
private const val SLOT_ADD_CONTROL_LOST = 17 // IRadialController
private const val SLOT_REMOVE_CONTROL_LOST = 18 // IRadialController
private const val SLOT_ADD_ROTATION_CHANGED = 19 // IRadialController
private const val SLOT_REMOVE_ROTATION_CHANGED = 20 // IRadialController
private const val SLOT_ADD_BUTTON_CLICKED = 21 // IRadialController
private const val SLOT_REMOVE_BUTTON_CLICKED = 22 // IRadialController
private const val SLOT_ADD_CONTROL_ACQUIRED = 23 // IRadialController
private const val SLOT_REMOVE_CONTROL_ACQUIRED = 24 // IRadialController
private const val SLOT_MENU_GET_SELECTED_ITEM = 9 // IRadialControllerMenu
private const val SLOT_MENU_SELECT_ITEM = 10 // IRadialControllerMenu
private const val SLOT_ROTATION_DELTA = 6 // IRadialControllerRotationChangedEventArgs

/** A WinRT object's method at [slot]: the function pointer, with `this` still to be passed. */
internal fun vtableSlot(objectPointer: Pointer, slot: Int): Pointer =
    objectPointer.getPointer(0L).getPointer(slot.toLong() * Native.POINTER_SIZE)

/** Call [slot] of [objectPointer] with [args], answering the `HRESULT`. */
internal fun call(objectPointer: Pointer, slot: Int, vararg args: Any?): Int =
    Function.getFunction(vtableSlot(objectPointer, slot), Function.ALT_CONVENTION)
        .invokeInt(arrayOf(objectPointer, *args))

/** `IUnknown::Release` — slot 2 of every COM object. */
internal fun release(objectPointer: Pointer?) {
    if (objectPointer == null) return
    runCatching { call(objectPointer, SLOT_RELEASE) }
}

internal fun hresult(value: Int): String = String.format(Locale.ROOT, "0x%08X", value)

// The four interfaces a handler has to answer by name.
internal const val IID_UNKNOWN = "00000000-0000-0000-C000-000000000046"
internal const val IID_AGILE_OBJECT = "94EA2B94-E9CC-49E0-C0FF-EE64CA8F5B90"
private const val IID_MARSHAL = "00000003-0000-0000-C000-000000000046"

/** `INoMarshal`: "this object must never be marshaled" — a claim this handler cannot make, see below. */
private const val IID_NO_MARSHAL = "ECC8691B-C1DB-4DC0-855E-65F6C551AF49"

/** `IdentityUnmarshal`, COM's internal "I unmarshal objects myself" marker — refused, see below. */
private const val IID_IDENTITY_UNMARSHAL = "0000001B-0000-0000-C000-000000000046"

/**
 * The two delegate interfaces this file implements, **measured** from the radial controller rather than
 * guessed: `ITypedEventHandler<RadialController, RadialControllerRotationChangedEventArgs>` and its
 * `ButtonClicked` twin are closed generics, so their IIDs are parameterised hashes that appear in no
 * header — the probe logged them, and they are recorded here (`docs/desktop-workstation.md`).
 */
private const val IID_ROTATION_HANDLER = "8FE73AC9-8A36-5152-815D-03310EE8BF85"
private const val IID_BUTTON_HANDLER = "D09D9FCC-EDB8-56C0-856D-70E477A9DDF3"

internal const val HRESULT_OK = 0
internal const val HRESULT_NO_INTERFACE = 0x80004002.toInt()

/** `QueryInterface(self, REFIID, void**)`. */
internal fun interface ComQueryInterface : StdCallLibrary.StdCallCallback {
    fun callback(self: Pointer, iid: Pointer, out: Pointer): Int
}

/** `AddRef` and `Release`, which for a handler that never dies are counters no one reads. */
internal fun interface ComRefCount : StdCallLibrary.StdCallCallback {
    fun callback(self: Pointer): Int
}

/** `TypedEventHandler::Invoke(self, sender, args)` — the one method of a WinRT event handler. */
private fun interface ComInvoke : StdCallLibrary.StdCallCallback {
    fun callback(self: Pointer?, sender: Pointer?, args: Pointer?): Int
}

/** `ole32!CoCreateFreeThreadedMarshaler` and task-memory allocator for `IInspectable::GetIids`. */
internal interface Ole32Library : StdCallLibrary {
    fun CoCreateFreeThreadedMarshaler(outer: Pointer?, marshaler: PointerByReference): Int
    fun CoTaskMemAlloc(cb: Long): Pointer?
    fun CoTaskMemFree(pv: Pointer?)
}

/**
 * One WinRT event handler, as an object the JVM owns: a block of memory whose first word points at a
 * vtable.
 *
 * The delegate ABI is **`IUnknown` + `Invoke`**, four slots. `IInspectable` is refused: it has three
 * extra methods, so sharing its pointer would send a real event to `GetIids` instead of `Invoke`.
 * Reference: https://learn.microsoft.com/en-us/uwp/winrt-cref/winrt-type-system#delegates
 *
 * `IMarshal` is answered by a **free-threaded marshaler** (`CoCreateFreeThreadedMarshaler`) rather than
 * by writing the interface out: registering a handler is exactly the moment WinRT marshals it, and the
 * run without one got `CO_E_NOT_SUPPORTED` (0x80004021) from both `add_RotationChanged` and
 * `add_ButtonClicked` — the object was refused, not the rotation. With the marshaler the handler is
 * genuinely free-threaded, which is also true of it: [invoke] may run on Windows' thread and the caller
 * is the one that marshals.
 *
 * Every parameter is a [Pointer] or a primitive: JNA's callback trampolines marshal those, and a
 * `ByReference` there is a shape not worth betting a window on.
 */
internal class ComHandler(
    private val invoke: (args: Pointer?) -> Unit,
    private val log: (String) -> Unit,
    delegateIid: String,
) {

    /** The object pointer WinRT is handed: `this` for every method, and its own vtable. */
    val objectPointer: Memory

    @Suppress("unused") // Holds the callbacks and the vtable alive for as long as the handler lives.
    private val kept: List<Any>

    /** The free-threaded marshaler that answers `IMarshal`, or null when ole32 refused one. */
    private val marshaler: Pointer?

    init {
        val self = Memory(Native.POINTER_SIZE.toLong())
        val unknown = comGuid(IID_UNKNOWN)
        val agile = comGuid(IID_AGILE_OBJECT)
        val marshal = comGuid(IID_MARSHAL)
        val noMarshal = comGuid(IID_NO_MARSHAL)
        val identity = comGuid(IID_IDENTITY_UNMARSHAL)
        val delegate = comGuid(delegateIid)
        marshaler = runCatching {
            val ole32 = Native.load("ole32", Ole32Library::class.java) as Ole32Library
            val out = PointerByReference()
            val hr = ole32.CoCreateFreeThreadedMarshaler(null, out)
            if (hr < 0) {
                log("dial: no free-threaded marshaler (${hresult(hr)})")
                null
            } else {
                out.value
            }
        }.getOrElse {
            log("dial: no free-threaded marshaler (${it.message})")
            null
        }
        val query = ComQueryInterface { pointer, iid, out ->
            val answer = when {
                // The whitelist is deliberate: answering `S_OK` to an interface this table does not
                // implement is a promise to answer its methods, and this table has four slots. Two
                // measurement runs proved the cost — `INoMarshal` answered `S_OK` (a lie: this object is
                // marshaled by the FTM below) produced `CO_E_NOT_SUPPORTED`, and `IdentityUnmarshal`
                // answered `S_OK` sent COM into methods this delegate does not implement.
                iid.isGuid(noMarshal) || iid.isGuid(identity) -> HRESULT_NO_INTERFACE
                iid.isGuid(marshal) -> marshaler?.let { ftm ->
                    // The marshaler's own QueryInterface: the interface is its, not this table's.
                    Function.getFunction(vtableSlot(ftm, 0), Function.ALT_CONVENTION)
                        .invokeInt(arrayOf(ftm, iid, out))
                } ?: HRESULT_NO_INTERFACE
                iid.isGuid(unknown) || iid.isGuid(agile) -> HRESULT_OK
                iid.isGuid(delegate) -> HRESULT_OK
                else -> HRESULT_NO_INTERFACE
            }
            if (answer == HRESULT_OK && !iid.isGuid(marshal)) out.setPointer(0L, pointer)
            if (answer < 0) out.setPointer(0L, null)
            answer
        }
        val addRef = ComRefCount { 2 }
        val releaseRef = ComRefCount { 1 }
        val call = ComInvoke { _, _, args ->
            runCatching { invoke(args) }
            HRESULT_OK
        }
        val vtable = Memory(4L * Native.POINTER_SIZE)
        val slots = listOf<com.sun.jna.Callback>(query, addRef, releaseRef, call)
        for ((index, slot) in slots.withIndex()) {
            vtable.setPointer(index.toLong() * Native.POINTER_SIZE, CallbackReference.getFunctionPointer(slot))
        }
        self.setPointer(0L, vtable)
        objectPointer = self
        kept = slots + listOf(vtable, unknown, agile, marshal, noMarshal, identity, delegate)
    }

    /** Give the marshaler back once the events that used it are gone. */
    fun releaseMarshaler() {
        release(marshaler)
    }
}

/** A GUID as text, for the diagnostics log: `Data1`–`Data3` big-endian, `Data4` as bytes. */
internal fun Pointer.guidText(): String = buildString {
    append(String.format(Locale.ROOT, "%08X-%04X-%04X-", getInt(0), getShort(4).toInt() and 0xFFFF, getShort(6).toInt() and 0xFFFF))
    for (index in 8..15) {
        append(String.format(Locale.ROOT, "%02X", getByte(index.toLong()).toInt() and 0xFF))
        if (index == 9) append('-')
    }
}

/** `16` bytes of [iid] compared with a GUID built by [comGuid]. */
internal fun Pointer.isGuid(expected: Memory): Boolean {
    for (offset in 0 until 16) {
        if (getByte(offset.toLong()) != expected.getByte(offset.toLong())) return false
    }
    return true
}

/**
 * One event's delta, in degrees, read out of `IRadialControllerRotationChangedEventArgs`.
 *
 * `RotationDeltaInDegrees` is the interface's **first** method after `IInspectable` (slot 6), quoted from
 * `windows.ui.input.h`; a slot off by one here would answer a zero for every turn and look exactly like a
 * dial Windows never saw.
 */
private fun rotationDelta(args: Pointer?): Double {
    if (args == null) return 0.0
    val out = Memory(8)
    val hr = call(args, SLOT_ROTATION_DELTA, out)
    return if (hr >= 0) out.getDouble(0) else 0.0
}

/** How often a running turn writes one line: enough to see the dial work, far short of a 400/s flood. */
private const val ROTATION_LOG_NANOS = 250L * 1_000_000L

/**
 * The rotation handler: the event's delta to [onRotation], and **one log line per turn** — the first
 * event, then at most one every 250 ms.
 *
 * The line is what tells a reader *why* a dial does nothing: a window that receives nothing stays silent,
 * while a window that receives rotation says so (`dial: rotation 12.00° (#1)`) and the zoom itself is the
 * only thing left to check. Without it, "no event" and "no handler" read the same in the log.
 */
private fun rotationHandler(onRotation: (Double) -> Unit, log: (String) -> Unit): ComHandler {
    val events = AtomicInteger()
    val lastLog = AtomicLong()
    return ComHandler({ args ->
        val degrees = rotationDelta(args)
        val count = events.incrementAndGet()
        val now = System.nanoTime()
        if (count == 1 || now - lastLog.get() >= ROTATION_LOG_NANOS) {
            lastLog.set(now)
            log("dial: rotation ${String.format(Locale.ROOT, "%.2f", degrees)}° (#$count)")
        }
        onRotation(degrees)
    }, log, IID_ROTATION_HANDLER)
}

/**
 * A live `RadialController` bound to [TabletDial.open]'s window with a 5-tool native radial menu,
 * adaptive rotation resolution / automatic haptic feedback, and `ControlAcquired` / `ControlLost`.
 */
internal class TabletDial private constructor(
    private val combase: CombaseLibrary,
    private val staLoop: DialStaLoop,
    private val closedLatch: CountDownLatch,
    private val controller: Pointer,
    private val dialMenu: MultiDialMenu,
    initialMode: DialMode,
    initialHapticDetents: Boolean,
    private val onModeSelectedCallback: (DialMode) -> Unit,
    private val log: (String) -> Unit,
) : AutoCloseable {

    /** True once the rotation event is registered — the one claim this class makes. */
    val attached: Boolean = true

    /** True once a real rotation, button click, or radial menu invocation arrived from hardware. */
    @Volatile
    var hardwareSeen: Boolean = false
        internal set

    @Volatile
    private var currentMode: DialMode = initialMode

    @Volatile
    private var hapticDetents: Boolean = initialHapticDetents

    @Volatile
    private var initialSelectionPending: Boolean = true

    private var pendingProgrammaticMode: DialMode? = initialMode

    /** Re-select this window's active custom tool (after focus regain or reconnect). */
    fun selectTool(): Boolean = staLoop.invoke(false) { selectToolOnSta() }

    /** Non-blocking tool and feel resync safe to invoke from the HWND thread. */
    fun resyncToolAsync() { staLoop.post { selectToolOnSta() } }

    private fun selectToolOnSta(): Boolean {
        val entry = dialMenu.entryFor(currentMode) ?: return false
        pendingProgrammaticMode = entry.mode
        val hr = call(dialMenu.menu, SLOT_MENU_SELECT_ITEM, entry.item)
        configureDialFeel(controller, entry.mode, hapticDetents, log)
        log("dial: tool re-selected mode=${entry.mode.name} hr=${hresult(hr)}")
        return hr >= 0
    }

    /** Switch the radial menu selection and update rotation resolution / haptic feedback on the STA. */
    fun selectMode(mode: DialMode, hapticDetents: Boolean): Boolean = staLoop.invoke(false) {
        initialSelectionPending = false
        currentMode = mode
        this.hapticDetents = hapticDetents
        val entry = dialMenu.entryFor(mode)
        pendingProgrammaticMode = entry?.mode
        val selOk = entry != null && call(dialMenu.menu, SLOT_MENU_SELECT_ITEM, entry.item) >= 0
        configureDialFeel(controller, mode, hapticDetents, log)
        selOk
    }

    /** Update automatic haptic feedback on the STA without resetting the currently selected radial mode. */
    fun updateHapticDetents(enabled: Boolean) {
        staLoop.post { hapticDetents = enabled; configureDialFeel(controller, currentMode, enabled, log) }
    }

    internal fun markHardwareInteraction() { hardwareSeen = true; initialSelectionPending = false }
    internal fun onControlLostOnSta() { initialSelectionPending = false; pendingProgrammaticMode = null }

    internal fun onControlAcquiredOnSta() {
        if (initialSelectionPending) applyPendingInitialSelectionOnSta(clearEvenIfUnconfirmed = false)
        else syncSelectedOnSta(notify = true)
    }

    /** Apply pending startup selection once focus settles, or sync the active radial tool afterwards. */
    fun syncOnWindowFocus() {
        staLoop.invoke(Unit) {
            if (initialSelectionPending) applyPendingInitialSelectionOnSta(clearEvenIfUnconfirmed = true)
            else if (syncSelectedOnSta(notify = true) == null) selectToolOnSta()
        }
    }

    /** Query Windows' active radial menu item and sync [currentMode] / feel / listener if it changed. */
    fun syncSelectedTool(notify: Boolean = true): DialMode? = staLoop.invoke(null) { syncSelectedOnSta(notify) }

    private fun readSelectedModeOnSta(): DialMode? {
        val out = PointerByReference()
        if (call(dialMenu.menu, SLOT_MENU_GET_SELECTED_ITEM, out) < 0) return null
        val selected = out.value ?: return null
        return dialMenu.modeOf(combase, selected).also { release(selected) }
    }

    private fun applyPendingInitialSelectionOnSta(clearEvenIfUnconfirmed: Boolean) {
        val active = readSelectedModeOnSta()
        if (active == currentMode) {
            initialSelectionPending = false
            pendingProgrammaticMode = null
            configureDialFeel(controller, currentMode, hapticDetents, log)
            log("dial: initial radial item confirmed=${currentMode.name}")
            return
        }
        val entry = dialMenu.entryFor(currentMode) ?: run { initialSelectionPending = false; return }
        pendingProgrammaticMode = entry.mode
        val hr = call(dialMenu.menu, SLOT_MENU_SELECT_ITEM, entry.item)
        configureDialFeel(controller, currentMode, hapticDetents, log)
        val verified = readSelectedModeOnSta()
        if (verified == entry.mode || clearEvenIfUnconfirmed) {
            initialSelectionPending = false
            log("dial: initial radial item applied=${entry.mode.name} hr=${hresult(hr)} active=${verified?.name ?: "null"}")
        } else {
            log("dial: initial radial item deferred=${entry.mode.name} hr=${hresult(hr)} active=${verified?.name ?: "null"}")
        }
    }

    internal fun syncSelectedOnSta(notify: Boolean): DialMode? {
        val mode = readSelectedModeOnSta()
        if (mode == null) {
            log("dial: selected menu item is null or unknown")
            return null
        }
        log("dial: active radial item=${mode.name}")
        if (mode != currentMode) {
            currentMode = mode; hardwareSeen = true
            configureDialFeel(controller, mode, hapticDetents, log)
            if (notify) onModeSelectedCallback(mode)
        }
        return mode
    }

    internal fun applyInvokedModeOnSta(mode: DialMode) {
        if (pendingProgrammaticMode == mode) {
            pendingProgrammaticMode = null
            return
        }
        pendingProgrammaticMode = null
        initialSelectionPending = false
        hardwareSeen = true
        if (mode != currentMode) {
            currentMode = mode
            configureDialFeel(controller, mode, hapticDetents, log)
            onModeSelectedCallback(mode)
        }
    }

    /** True when the menu's active custom tool is any of this window's registered items. */
    fun isToolActive(): Boolean = staLoop.invoke(false) { readSelectedModeOnSta() != null }

    override fun close() {
        staLoop.quit()
        if (staLoop.isPumpThread()) return
        runCatching { closedLatch.await(2, TimeUnit.SECONDS) }
    }

    companion object {
        private const val CLASS_CONTROLLER = "Windows.UI.Input.RadialController"
        const val MENU_LABEL = "MobiXournal"
        private const val IID_INTEROP = "1B0535C9-57AD-45C1-9D79-AD5C34360513"
        private const val IID_CONTROLLER = "3055D1C8-DF51-43D4-B23B-0E1037467A09"
        private const val RO_INIT_SINGLETHREADED = 0
        private val RPC_E_CHANGED_MODE = 0x80010106.toInt()

        fun open(
            window: Window,
            onRotation: (Double) -> Unit,
            onClick: () -> Unit,
            log: (String) -> Unit,
            initialMode: DialMode = DialMode.ZOOM,
            hapticDetents: Boolean = true,
            onModeSelected: (DialMode) -> Unit = {},
            onControlChanged: (Boolean) -> Unit = {},
        ): TabletDial? {
            val combase = runCatching { Native.load("combase", CombaseLibrary::class.java) as CombaseLibrary }.getOrElse {
                log("dial: combase unavailable (${it.message})")
                return null
            }
            val user32 = runCatching { Native.load("user32", DialUser32::class.java) as DialUser32 }.getOrElse {
                log("dial: user32 unavailable (${it.message})")
                return null
            }
            val kernel32 = runCatching { Native.load("kernel32", DialKernel32::class.java) as DialKernel32 }.getOrElse {
                log("dial: kernel32 unavailable (${it.message})")
                return null
            }
            val hwnd = runCatching { Native.getWindowPointer(window) }.getOrNull() ?: run {
                log("dial: the window has no handle yet")
                return null
            }
            val readyLatch = CountDownLatch(1)
            val closedLatch = CountDownLatch(1)
            val result = AtomicReference<TabletDial?>(null)
            val thread = Thread({
                runStaThread(
                    combase, user32, kernel32, hwnd, initialMode, hapticDetents,
                    onRotation, onClick, onModeSelected, onControlChanged, log, readyLatch, closedLatch, result,
                )
            }, "mobix-dial-sta")
            thread.isDaemon = true
            thread.start()
            runCatching { readyLatch.await(5, TimeUnit.SECONDS) }
            return result.get()
        }

        private fun runStaThread(
            combase: CombaseLibrary,
            user32: DialUser32,
            kernel32: DialKernel32,
            hwnd: Pointer,
            initialMode: DialMode,
            hapticDetents: Boolean,
            onRotation: (Double) -> Unit,
            onClick: () -> Unit,
            onModeSelected: (DialMode) -> Unit,
            onControlChanged: (Boolean) -> Unit,
            log: (String) -> Unit,
            readyLatch: CountDownLatch,
            closedLatch: CountDownLatch,
            result: AtomicReference<TabletDial?>,
        ) {
            val apartment = combase.RoInitialize(RO_INIT_SINGLETHREADED)
            if (apartment < 0 && apartment != RPC_E_CHANGED_MODE) {
                log("dial: RoInitialize refused (${hresult(apartment)})")
                readyLatch.countDown()
                closedLatch.countDown()
                return
            }
            val initializedApartment = apartment == HRESULT_OK
            user32.PeekMessageW(Memory(DialStaLoop.MSG_BYTES), null, 0, 0, DialStaLoop.PM_NOREMOVE)
            val staLoop = DialStaLoop(user32, kernel32.GetCurrentThreadId())
            val instanceRef = AtomicReference<TabletDial?>(null)
            val resources = openOnStaThread(
                combase, hwnd, initialMode, hapticDetents,
                onRotation = { deg -> instanceRef.get()?.markHardwareInteraction(); onRotation(deg) },
                onClick = { instanceRef.get()?.markHardwareInteraction(); onClick() },
                onModeSelected = { mode ->
                    staLoop.post { instanceRef.get()?.applyInvokedModeOnSta(mode) }
                },
                onControlChanged = { acquired ->
                    staLoop.post {
                        if (acquired) instanceRef.get()?.onControlAcquiredOnSta()
                        else instanceRef.get()?.onControlLostOnSta()
                    }
                    onControlChanged(acquired)
                },
                log = log,
            )
            if (resources == null) {
                if (initializedApartment) runCatching { combase.RoUninitialize() }
                readyLatch.countDown()
                closedLatch.countDown()
                return
            }
            val dial = TabletDial(
                combase, staLoop, closedLatch, resources.controller, resources.menu,
                initialMode, hapticDetents, onModeSelected, log,
            )
            instanceRef.set(dial)
            result.set(dial)
            readyLatch.countDown()
            staLoop.runPump {
                resources.releaseAll()
                if (initializedApartment) runCatching { combase.RoUninitialize() }
                closedLatch.countDown()
            }
        }

        private class DialResources(
            val controller: Pointer,
            val menu: MultiDialMenu,
            val handlers: List<ComHandler>,
            val rotationToken: Long,
            val buttonToken: Long,
            val acquiredToken: Long,
            val lostToken: Long,
        ) {
            fun releaseAll() {
                if (rotationToken != 0L) runCatching { call(controller, SLOT_REMOVE_ROTATION_CHANGED, rotationToken) }
                if (buttonToken != 0L) runCatching { call(controller, SLOT_REMOVE_BUTTON_CLICKED, buttonToken) }
                if (acquiredToken != 0L) runCatching { call(controller, SLOT_REMOVE_CONTROL_ACQUIRED, acquiredToken) }
                if (lostToken != 0L) runCatching { call(controller, SLOT_REMOVE_CONTROL_LOST, lostToken) }
                handlers.forEach { it.releaseMarshaler() }
                menu.releaseAll()
                release(controller)
            }
        }

        private fun openOnStaThread(
            combase: CombaseLibrary,
            hwnd: Pointer,
            initialMode: DialMode,
            hapticDetents: Boolean,
            onRotation: (Double) -> Unit,
            onClick: () -> Unit,
            onModeSelected: (DialMode) -> Unit,
            onControlChanged: (Boolean) -> Unit,
            log: (String) -> Unit,
        ): DialResources? {
            val interop = activationFactory(combase, CLASS_CONTROLLER, IID_INTEROP, log) ?: return null
            val controllerRef = PointerByReference()
            val created = call(interop, SLOT_CREATE_FOR_WINDOW, hwnd, comGuid(IID_CONTROLLER), controllerRef)
            release(interop)
            val controller = controllerRef.value
            if (created < 0 || controller == null) {
                log("dial: CreateForWindow refused (${hresult(created)})")
                return null
            }
            log("dial: controller bound to the window")
            configureDialFeel(controller, initialMode, hapticDetents, log)
            val wired = buildRadialMenu(
                combase, controller, hwnd, initialMode,
                onModeInvoked = onModeSelected,
                log = log,
            ) ?: run {
                release(controller)
                return null
            }
            val rotation = rotationHandler(onRotation, log)
            val button = ComHandler({ log("dial: button clicked"); onClick() }, log, IID_BUTTON_HANDLER)
            val acquired = ComHandler({ log("dial: control acquired"); onControlChanged(true) }, log, IID_CONTROL_ACQUIRED_HANDLER)
            val lost = ComHandler({ log("dial: control lost"); onControlChanged(false) }, log, IID_CONTROL_LOST_HANDLER)
            val rotationToken = Memory(8)
            val buttonToken = Memory(8)
            val acquiredToken = Memory(8)
            val lostToken = Memory(8)
            val rotationHr = call(controller, SLOT_ADD_ROTATION_CHANGED, rotation.objectPointer, rotationToken)
            val buttonHr = call(controller, SLOT_ADD_BUTTON_CLICKED, button.objectPointer, buttonToken)
            val acquiredHr = call(controller, SLOT_ADD_CONTROL_ACQUIRED, acquired.objectPointer, acquiredToken)
            val lostHr = call(controller, SLOT_ADD_CONTROL_LOST, lost.objectPointer, lostToken)
            log(
                "dial: rotation hr=${hresult(rotationHr)}, button hr=${hresult(buttonHr)}, " +
                    "acquired hr=${hresult(acquiredHr)}, lost hr=${hresult(lostHr)}",
            )
            if (rotationHr < 0) {
                listOf(rotation, button, acquired, lost).forEach { it.releaseMarshaler() }
                wired.releaseAll()
                release(controller)
                return null
            }
            return DialResources(
                controller = controller,
                menu = wired,
                handlers = listOf(rotation, button, acquired, lost),
                rotationToken = rotationToken.getLong(0),
                buttonToken = if (buttonHr >= 0) buttonToken.getLong(0) else 0L,
                acquiredToken = if (acquiredHr >= 0) acquiredToken.getLong(0) else 0L,
                lostToken = if (lostHr >= 0) lostToken.getLong(0) else 0L,
            )
        }

        internal fun activationFactory(
            combase: CombaseLibrary,
            runtimeClass: String,
            iid: String,
            log: (String) -> Unit,
        ): Pointer? {
            val classId = hstring(combase, runtimeClass) ?: run {
                log("dial: cannot name $runtimeClass")
                return null
            }
            val out = PointerByReference()
            val hr = combase.RoGetActivationFactory(classId, comGuid(iid), out)
            combase.WindowsDeleteString(classId)
            if (hr < 0) {
                log("dial: no factory for $runtimeClass (${hresult(hr)})")
                return null
            }
            return out.value
        }

        internal fun hstring(combase: CombaseLibrary, text: String): Pointer? {
            val out = PointerByReference()
            val hr = combase.WindowsCreateString(WString(text), text.length, out)
            return if (hr >= 0) out.value else null
        }
    }
}
