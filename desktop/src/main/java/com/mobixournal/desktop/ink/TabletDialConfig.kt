package com.mobixournal.desktop.ink

import com.sun.jna.Callback
import com.sun.jna.CallbackReference
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.ptr.PointerByReference
import com.sun.jna.win32.StdCallLibrary
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.TimeUnit

/**
 * Clears Windows' built-in radial tools (`Volume`, `Scroll`, `Zoom`, `Undo`) from the window's dial
 * context via `RadialControllerConfiguration::SetDefaultMenuItems` with an empty
 * `IIterable<RadialControllerSystemMenuItemKind>`.
 *
 * Without this step, Windows keeps its default **Volume** tool active for the window's context even
 * when `IRadialControllerMenu::SelectMenuItem` returns `S_OK`, so turning the dial moves the system
 * volume and `RadialController` raises no `RotationChanged` events for the window.
 *
 * Microsoft's contract requires `SetDefaultMenuItems` to be called **after** the app's custom item is
 * appended to `IRadialControllerMenu::Items` (clearing all built-in tools before a custom tool exists
 * restores the default set) and followed by `SelectMenuItem`.
 */
private const val CLASS_CONFIGURATION = "Windows.UI.Input.RadialControllerConfiguration"

/** `IRadialControllerConfigurationInterop`, quoted from `RadialControllerInterop.h`. */
private const val IID_CONFIGURATION_INTEROP = "787CDAAC-3186-476D-87E4-B9374A7B9970"

/** `IRadialControllerConfiguration`, quoted from `windows.ui.input.h`. */
private const val IID_CONFIGURATION = "A6B79ECB-6A52-4430-910C-56370A9D6B42"

/** `IIterable<RadialControllerSystemMenuItemKind>`, quoted from `windows.ui.input.h`. */
internal const val IID_ITERABLE_MENU_KIND = "4516010F-FD98-5E1D-BF3F-AEAF79F1F3DA"

/** `IIterator<RadialControllerSystemMenuItemKind>`, quoted from `windows.ui.input.h`. */
internal const val IID_ITERATOR_MENU_KIND = "3FBC1858-A43E-54DC-B0E2-8B098BDDACF6"

/** `IInspectable`, the root of WinRT runtime classes and generic collection projections. */
internal const val IID_INSPECTABLE = "AF86E2E0-B12D-4C6A-9C5A-D7AA65101E90"

private const val SLOT_GET_FOR_WINDOW = 6 // IRadialControllerConfigurationInterop
private const val SLOT_SET_DEFAULT_MENU_ITEMS = 6 // IRadialControllerConfiguration
private const val SLOT_GET_MENU = 6 // IRadialController
private const val SLOT_PUT_ROTATION_RESOLUTION = 8 // IRadialController
private const val SLOT_PUT_HAPTIC_FEEDBACK = 10 // IRadialController
private const val SLOT_MENU_GET_ITEMS = 6 // IRadialControllerMenu
private const val SLOT_MENU_SELECT_ITEM = 10 // IRadialControllerMenu
private const val SLOT_VECTOR_APPEND = 13 // IVector<T>
private const val SLOT_VECTOR_CLEAR = 15 // IVector<T>
private const val SLOT_CREATE_FROM_KNOWN_ICON = 7 // IRadialControllerMenuItemStatics
private const val SLOT_ITEM_GET_DISPLAY_TEXT = 6 // IRadialControllerMenuItem
private const val SLOT_ITEM_ADD_INVOKED = 9 // IRadialControllerMenuItem
private const val SLOT_ITEM_REMOVE_INVOKED = 10 // IRadialControllerMenuItem

private const val CLASS_MENU_ITEM = "Windows.UI.Input.RadialControllerMenuItem"
private const val IID_ITEM_STATICS = "249E0887-D842-4524-9DF8-E0D647EDC887"

/** Verified from `Windows.UI.winmd` — closed generic delegate IIDs for radial controller events. */
internal const val IID_CONTROL_ACQUIRED_HANDLER = "4EC5F3FD-B217-5452-A2BD-9725CE9F6675"
internal const val IID_CONTROL_LOST_HANDLER = "5E0F93B1-C2F2-5351-82AA-6CF5F4C2D068"
internal const val IID_MENU_ITEM_INVOKED_HANDLER = "5C90D6FB-E4F8-5BE2-8544-9DE33F82C41A"

private const val HRESULT_BOUNDS = 0x8000000B.toInt()
private const val HRESULT_OUT_OF_MEMORY = 0x8007000E.toInt()

/** `IInspectable::GetIids(self, ULONG *iidCount, IID **iids)`. */
private fun interface ComGetIids : com.sun.jna.win32.StdCallLibrary.StdCallCallback {
    fun callback(self: Pointer, iidCount: Pointer, iids: Pointer): Int
}

/** `IInspectable::GetRuntimeClassName`, `GetTrustLevel`, `IIterable::First`, `IIterator::get_Current`, `get_HasCurrent`, `MoveNext`. */
private fun interface ComOutPointer : com.sun.jna.win32.StdCallLibrary.StdCallCallback {
    fun callback(self: Pointer, out: Pointer): Int
}

/** `IIterator::GetMany(self, UINT capacity, T *items, UINT *actual)`. */
private fun interface ComGetMany : com.sun.jna.win32.StdCallLibrary.StdCallCallback {
    fun callback(self: Pointer, capacity: Int, items: Pointer?, actual: Pointer): Int
}

/**
 * A zero-element `IIterable<RadialControllerSystemMenuItemKind>` and its companion
 * `IIterator<RadialControllerSystemMenuItemKind>`, laid out as native COM vtables.
 *
 * Unlike event delegates, `IIterable<T>` and `IIterator<T>` inherit from `IInspectable` (slots 0–5),
 * so `First` is at slot 6 and `get_Current`, `get_HasCurrent`, `MoveNext`, `GetMany` are at slots 6–9.
 * Both `QueryInterface` tables whitelist only `IUnknown`, `IInspectable`, `IAgileObject`, and their
 * own parameterised interface IID — refusing internal COM probing IIDs (such as
 * `2132B005-C604-4354-85BD-8F2E24181B0C`) with `E_NOINTERFACE` so `twinapi.appcore` never calls a
 * method outside this vtable.
 */
internal class EmptySystemMenuItems(private val log: (String) -> Unit = {}) {

    /** The `IIterable<RadialControllerSystemMenuItemKind>` object pointer passed to `SetDefaultMenuItems`. */
    val iterablePointer: Memory

    /** The `IIterator<RadialControllerSystemMenuItemKind>` object pointer returned by `First()`. */
    val iteratorPointer: Memory

    @Suppress("unused") // Keeps callbacks, vtables, and GUID buffers pinned for the lifetime of this instance.
    private val kept: List<Any>

    init {
        val unknown = comGuid(IID_UNKNOWN)
        val inspectable = comGuid(IID_INSPECTABLE)
        val agile = comGuid(IID_AGILE_OBJECT)
        val iterableGuid = comGuid(IID_ITERABLE_MENU_KIND)
        val iteratorGuid = comGuid(IID_ITERATOR_MENU_KIND)
        val ole32 = runCatching { Native.load("ole32", Ole32Library::class.java) as Ole32Library }.getOrNull()

        val iteratorSelf = Memory(Native.POINTER_SIZE.toLong())
        val iteratorQuery = ComQueryInterface { pointer, iid, out ->
            val ok = iid.isGuid(unknown) || iid.isGuid(inspectable) || iid.isGuid(agile) || iid.isGuid(iteratorGuid)
            if (ok) {
                out.setPointer(0L, pointer)
                HRESULT_OK
            } else {
                out.setPointer(0L, null)
                HRESULT_NO_INTERFACE
            }
        }
        val addRef = ComRefCount { 2 }
        val releaseRef = ComRefCount { 1 }
        val iteratorGetIids = getIidsCallback(ole32, iteratorGuid)
        val runtimeClassName = ComOutPointer { _, out ->
            out.setPointer(0L, null)
            HRESULT_OK
        }
        val trustLevel = ComOutPointer { _, out ->
            out.setInt(0L, 0) // BaseTrust
            HRESULT_OK
        }
        val getCurrent = ComOutPointer { _, out ->
            out.setInt(0L, 0)
            HRESULT_BOUNDS
        }
        val hasCurrent = ComOutPointer { _, out ->
            // WinRT ABI `boolean` is a single byte; `false` is `0`.
            out.setByte(0L, 0)
            HRESULT_OK
        }
        val moveNext = ComOutPointer { _, out ->
            out.setByte(0L, 0)
            HRESULT_OK
        }
        val getMany = ComGetMany { _, _, _, actual ->
            actual.setInt(0L, 0)
            HRESULT_OK
        }
        val iteratorSlots = listOf<Callback>(
            iteratorQuery,
            addRef,
            releaseRef,
            iteratorGetIids,
            runtimeClassName,
            trustLevel,
            getCurrent,
            hasCurrent,
            moveNext,
            getMany,
        )
        val iteratorVtable = buildVtable(iteratorSlots)
        iteratorSelf.setPointer(0L, iteratorVtable)
        iteratorPointer = iteratorSelf

        val iterableSelf = Memory(Native.POINTER_SIZE.toLong())
        val iterableQuery = ComQueryInterface { pointer, iid, out ->
            log("dial: iterable asked for ${iid.guidText()}")
            val ok = iid.isGuid(unknown) || iid.isGuid(inspectable) || iid.isGuid(agile) || iid.isGuid(iterableGuid)
            if (ok) {
                out.setPointer(0L, pointer)
                HRESULT_OK
            } else {
                out.setPointer(0L, null)
                HRESULT_NO_INTERFACE
            }
        }
        val iterableGetIids = getIidsCallback(ole32, iterableGuid)
        val first = ComOutPointer { _, out ->
            out.setPointer(0L, iteratorSelf)
            HRESULT_OK
        }
        val iterableSlots = listOf<Callback>(
            iterableQuery,
            addRef,
            releaseRef,
            iterableGetIids,
            runtimeClassName,
            trustLevel,
            first,
        )
        val iterableVtable = buildVtable(iterableSlots)
        iterableSelf.setPointer(0L, iterableVtable)
        iterablePointer = iterableSelf

        kept = iteratorSlots + iterableSlots + listOf(
            iteratorVtable,
            iterableVtable,
            unknown,
            inspectable,
            agile,
            iterableGuid,
            iteratorGuid,
        )
    }

    private fun getIidsCallback(ole32: Ole32Library?, interfaceGuid: Memory): ComGetIids =
        ComGetIids { _, iidCount, iids ->
            val block = ole32?.CoTaskMemAlloc(16L)
            if (block == null) {
                iidCount.setInt(0L, 0)
                iids.setPointer(0L, null)
                HRESULT_OUT_OF_MEMORY
            } else {
                block.write(0L, interfaceGuid.getByteArray(0L, 16), 0, 16)
                iidCount.setInt(0L, 1)
                iids.setPointer(0L, block)
                HRESULT_OK
            }
        }

    private fun buildVtable(slots: List<Callback>): Memory {
        val vtable = Memory(slots.size.toLong() * Native.POINTER_SIZE)
        for ((index, slot) in slots.withIndex()) {
            vtable.setPointer(index.toLong() * Native.POINTER_SIZE, CallbackReference.getFunctionPointer(slot))
        }
        return vtable
    }
}

/**
 * Remove Windows' built-in tools (`Volume`, `Scroll`, `Zoom`, `Undo`) from [hwnd]'s radial menu
 * configuration so only this window's custom **MobiXournal** item remains in the context.
 *
 * Passes `null` first so `twinapi.appcore` constructs its own native WinRT empty
 * `Vector<RadialControllerSystemMenuItemKind>` (which implements `IMarshal` for the out-of-process
 * `ImmersiveShellBroker` call to `explorer.exe`); when that is refused, [emptyItems] is handed over
 * instead, because "no menu items" must not be left to whichever of the two the build in front of us
 * accepts. Returns the live `IRadialControllerConfiguration` pointer so the caller keeps its
 * window-activation hook alive until `close()`.
 */
internal fun clearDefaultDialMenuItems(
    combase: CombaseLibrary,
    hwnd: Pointer,
    emptyItems: EmptySystemMenuItems?,
    log: (String) -> Unit,
): Pointer? {
    val interop = TabletDial.activationFactory(combase, CLASS_CONFIGURATION, IID_CONFIGURATION_INTEROP, log)
        ?: return null
    val configRef = PointerByReference()
    val got = call(interop, SLOT_GET_FOR_WINDOW, hwnd, comGuid(IID_CONFIGURATION), configRef)
    release(interop)
    val config = configRef.value
    if (got < 0 || config == null) {
        log("dial: GetForWindow configuration refused (${hresult(got)})")
        release(config)
        return null
    }
    var cleared = call(config, SLOT_SET_DEFAULT_MENU_ITEMS, null)
    log("dial: default menu items cleared with null hr=${hresult(cleared)}")
    if (cleared < 0 && emptyItems != null) {
        cleared = call(config, SLOT_SET_DEFAULT_MENU_ITEMS, emptyItems.iterablePointer)
        log("dial: default menu items cleared with an empty vector hr=${hresult(cleared)}")
    }
    if (cleared < 0) {
        release(config)
        return null
    }
    return config
}

internal data class RadialMenuEntry(
    val mode: DialMode,
    val item: Pointer,
    val invokedHandler: ComHandler,
    val invokedToken: Long,
)

/**
 * Multi-tool radial controller menu: holds the menu pointer, its item vector, all registered custom
 * entries (each with its own `Invoked` delegate), the configuration object that keeps built-in tools
 * cleared, and the companion empty iterable.
 */
internal class MultiDialMenu(
    val menu: Pointer,
    val items: Pointer,
    val entries: List<RadialMenuEntry>,
    val config: Pointer?,
    @Suppress("unused") val emptyItems: EmptySystemMenuItems?,
) {
    fun entryFor(mode: DialMode): RadialMenuEntry? =
        entries.firstOrNull { it.mode == mode } ?: entries.firstOrNull()

    fun matchesItem(candidate: Pointer): Boolean = entries.any { it.item == candidate }

    /**
     * Resolve which [DialMode] a `GetSelectedMenuItem()` pointer corresponds to.
     * Checks pointer identity first, then falls back to `IRadialControllerMenuItem::get_DisplayText`
     * in case WinRT wraps the returned reference in a different COM proxy pointer.
     */
    fun modeOf(combase: CombaseLibrary, selected: Pointer): DialMode? {
        entries.firstOrNull { it.item == selected }?.let { return it.mode }
        val hstrRef = PointerByReference()
        val hr = runCatching { call(selected, SLOT_ITEM_GET_DISPLAY_TEXT, hstrRef) }.getOrDefault(-1)
        val hstr = hstrRef.value ?: return null
        if (hr < 0) return null
        return try {
            val lenRef = com.sun.jna.ptr.IntByReference(0)
            val raw = combase.WindowsGetStringRawBuffer(hstr, lenRef) ?: return null
            val text = raw.getWideString(0)
            entries.firstOrNull { it.mode.label.equals(text, ignoreCase = true) }?.mode
        } finally {
            runCatching { combase.WindowsDeleteString(hstr) }
        }
    }

    fun releaseAll() {
        for (entry in entries) {
            if (entry.invokedToken != 0L) {
                runCatching { call(entry.item, SLOT_ITEM_REMOVE_INVOKED, entry.invokedToken) }
            }
            entry.invokedHandler.releaseMarshaler()
            release(entry.item)
        }
        release(config)
        release(items)
        release(menu)
    }
}

/**
 * Apply per-mode rotation resolution and automatic haptic feedback to [controller].
 * Continuous modes (`Zoom`, `Scroll`) use 1° without clicks; discrete modes use detents + haptics.
 */
internal fun configureDialFeel(
    controller: Pointer,
    mode: DialMode,
    hapticDetents: Boolean,
    log: (String) -> Unit,
) {
    val resolution = if (mode.continuous) 1.0 else mode.resolutionDeg
    val resHr = call(controller, SLOT_PUT_ROTATION_RESOLUTION, resolution)
    val hapticsOn = if (!mode.continuous && hapticDetents) 1.toByte() else 0.toByte()
    val hapHr = call(controller, SLOT_PUT_HAPTIC_FEEDBACK, hapticsOn)
    log("dial: mode=${mode.name} res=${resolution}° hr=${hresult(resHr)}, haptic=${hapticsOn != 0.toByte()} hr=${hresult(hapHr)}")
}

/**
 * Build the 5-item native Windows radial menu, clear built-in system tools (`Volume`, `Scroll`,
 * `Zoom`, `Undo`), and select [initialMode].
 */
internal fun buildRadialMenu(
    combase: CombaseLibrary,
    controller: Pointer,
    hwnd: Pointer,
    initialMode: DialMode,
    onModeInvoked: (DialMode) -> Unit,
    log: (String) -> Unit,
): MultiDialMenu? {
    val menuRef = PointerByReference()
    val menuHr = call(controller, SLOT_GET_MENU, menuRef)
    val menu = menuRef.value
    if (menuHr < 0 || menu == null) {
        log("dial: the dial's menu is not available (${hresult(menuHr)})")
        release(menu)
        return null
    }
    val itemsRef = PointerByReference()
    val itemsHr = call(menu, SLOT_MENU_GET_ITEMS, itemsRef)
    val items = itemsRef.value
    if (items == null || itemsHr < 0) {
        log("dial: menu items vector unavailable (${hresult(itemsHr)})")
        release(items)
        release(menu)
        return null
    }
    val entries = createRadialMenuEntries(combase, onModeInvoked, log)
    if (entries.isEmpty()) {
        release(items)
        release(menu)
        return null
    }
    runCatching { call(items, SLOT_VECTOR_CLEAR) }
    var appendedCount = 0
    for (entry in entries) {
        if (call(items, SLOT_VECTOR_APPEND, entry.item) >= 0) appendedCount++
    }
    log("dial: menu items appended count=$appendedCount/${entries.size}")
    if (appendedCount == 0) {
        entries.forEach {
            if (it.invokedToken != 0L) runCatching { call(it.item, SLOT_ITEM_REMOVE_INVOKED, it.invokedToken) }
            it.invokedHandler.releaseMarshaler()
            release(it.item)
        }
        release(items)
        release(menu)
        return null
    }
    val emptyItems = EmptySystemMenuItems(log)
    val config = clearDefaultDialMenuItems(combase, hwnd, emptyItems, log)
    val multiMenu = MultiDialMenu(menu, items, entries, config, emptyItems)
    val initialEntry = multiMenu.entryFor(initialMode)
    if (initialEntry != null) {
        val selected = call(menu, SLOT_MENU_SELECT_ITEM, initialEntry.item)
        log("dial: menu item selected mode=${initialEntry.mode.name} hr=${hresult(selected)}")
    }
    return multiMenu
}

private fun createRadialMenuEntries(
    combase: CombaseLibrary,
    onModeInvoked: (DialMode) -> Unit,
    log: (String) -> Unit,
): List<RadialMenuEntry> {
    val statics = TabletDial.activationFactory(combase, CLASS_MENU_ITEM, IID_ITEM_STATICS, log) ?: return emptyList()
    val entries = mutableListOf<RadialMenuEntry>()
    try {
        for (mode in DialMode.RADIAL_MENU_MODES) {
            val text = TabletDial.hstring(combase, mode.label) ?: continue
            val out = PointerByReference()
            val hr = call(statics, SLOT_CREATE_FROM_KNOWN_ICON, text, mode.knownIcon, out)
            combase.WindowsDeleteString(text)
            val item = out.value
            if (hr < 0 || item == null) {
                log("dial: CreateFromKnownIcon(${mode.label}) refused (${hresult(hr)})")
                release(item)
                continue
            }
            val handler = ComHandler(
                invoke = {
                    log("dial: menu item invoked mode=${mode.name}")
                    onModeInvoked(mode)
                },
                log = log,
                delegateIid = IID_MENU_ITEM_INVOKED_HANDLER,
            )
            val tokenBuf = Memory(8)
            val invHr = call(item, SLOT_ITEM_ADD_INVOKED, handler.objectPointer, tokenBuf)
            if (invHr < 0) {
                log("dial: add_Invoked(${mode.label}) refused (${hresult(invHr)})")
            }
            entries += RadialMenuEntry(mode, item, handler, if (invHr >= 0) tokenBuf.getLong(0) else 0L)
        }
    } finally {
        release(statics)
    }
    return entries
}

internal interface DialUser32 : StdCallLibrary {
    fun PeekMessageW(msg: Pointer, hwnd: Pointer?, minFilter: Int, maxFilter: Int, removeMsg: Int): Boolean
    fun GetMessageW(msg: Pointer, hwnd: Pointer?, minFilter: Int, maxFilter: Int): Int
    fun TranslateMessage(msg: Pointer): Boolean
    fun DispatchMessageW(msg: Pointer): Pointer?
    fun PostThreadMessageW(threadId: Int, msg: Int, wParam: Long, lParam: Long): Boolean
}

internal interface DialKernel32 : StdCallLibrary {
    fun GetCurrentThreadId(): Int
}

/**
 * Dedicated Win32 Single-Threaded Apartment (STA) message pump for [TabletDial].
 *
 * AWT's `AWT-EventQueue-0` blocks in Java `Unsafe.park` and never pumps Win32 messages, so any WinRT
 * `InteractiveObjectDeviceManager` hidden `HWND_MESSAGE` window or `RadialControllerMenu` STA callback
 * created on `AWT-EventQueue-0` would never receive `ImmersiveShellBroker` (`explorer.exe`) item
 * selection calls or interactive-object rotation/click messages. Running all controller/menu/config
 * operations on this dedicated thread ensures both COM STA marshaling and Win32 `GetMessageW`
 * dispatching work continuously for the lifetime of the dial.
 */
internal class DialStaLoop(
    private val user32: DialUser32,
    private val threadId: Int,
) {
    private val staThread: Thread = Thread.currentThread()
    private val tasks = ConcurrentLinkedQueue<Runnable>()

    @Volatile
    private var stopped = false

    fun runPump(onStop: () -> Unit) {
        val msg = Memory(MSG_BYTES)
        try {
            while (!stopped) {
                val ret = user32.GetMessageW(msg, null, 0, 0)
                if (ret <= 0) break
                val messageId = msg.getInt(Native.POINTER_SIZE.toLong())
                if (messageId == WM_DIAL_TASK) {
                    drainTasks()
                } else {
                    user32.TranslateMessage(msg)
                    user32.DispatchMessageW(msg)
                }
            }
        } finally {
            stopped = true
            drainTasks()
            onStop()
        }
    }

    /** True on the pump's own thread — where a call must run inline, and where waiting on the loop would deadlock. */
    fun isPumpThread(): Boolean = Thread.currentThread() === staThread

    fun <T> invoke(defaultValue: T, block: () -> T): T {
        if (stopped) return defaultValue
        if (isPumpThread()) return runCatching(block).getOrDefault(defaultValue)
        val future = CompletableFuture<T>()
        tasks.add(
            Runnable {
                runCatching(block)
                    .onSuccess { future.complete(it) }
                    .onFailure { future.completeExceptionally(it) }
            },
        )
        if (!user32.PostThreadMessageW(threadId, WM_DIAL_TASK, 0L, 0L)) {
            return defaultValue
        }
        return runCatching { future.get(2, TimeUnit.SECONDS) }.getOrDefault(defaultValue)
    }

    /** Non-blocking enqueue onto the STA pump; safe to call from WinRT callback threads. */
    fun post(block: () -> Unit) {
        if (stopped) return
        tasks.add(Runnable { runCatching(block) })
        user32.PostThreadMessageW(threadId, WM_DIAL_TASK, 0L, 0L)
    }

    fun quit() {
        if (stopped) return
        stopped = true
        user32.PostThreadMessageW(threadId, WM_QUIT, 0L, 0L)
    }

    private fun drainTasks() {
        while (true) {
            val task = tasks.poll() ?: break
            runCatching { task.run() }
        }
    }

    companion object {
        const val PM_NOREMOVE = 0
        const val WM_QUIT = 0x0012
        private const val WM_DIAL_TASK = 0x8001 // WM_APP + 1
        const val MSG_BYTES = 64L
    }
}
