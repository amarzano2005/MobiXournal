package com.mobixournal.desktop.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Properties

/** Active target edited inside **Settings → Appearance & Layout → Customize bars**. */
enum class BarCustomTarget(val label: String) {
    TOOLBAR("Main toolbar"),
    FOCUS("Focus deck"),
}

/** Category grouping shown in the compact tool catalog. */
enum class BarToolCategory(val label: String) {
    WRITING("Writing"),
    DRAWING("Drawing & Insert"),
    SELECT_PAGE("Select & Page"),
    STRUCTURAL("Structure"),
}

/**
 * Tool slot or divider that can be placed on the desktop Main toolbar or Focus deck.
 * Both group menus (`ERASER_GROUP`, `TEXT_GROUP`, `STEM_GROUP`, …) and direct 1-click tools
 * (`FORMULA`, `AXES`, `PLOT`, `TABLE`, …) are supported so users can pick their workflow.
 */
enum class BarToolItem(
    val id: String,
    val label: String,
    val category: BarToolCategory,
    val hasMenu: Boolean = false,
) {
    PEN("pen", "Pen", BarToolCategory.WRITING),
    HIGHLIGHTER("highlighter", "Highlighter", BarToolCategory.WRITING),
    ERASER_GROUP("eraser", "Eraser", BarToolCategory.WRITING, hasMenu = true),
    TEXT_GROUP("text_group", "Text / Formula", BarToolCategory.WRITING, hasMenu = true),
    TEXT_ONLY("text", "Text box", BarToolCategory.WRITING),
    FORMULA("formula", "Formula", BarToolCategory.WRITING),

    LINES_GROUP("lines", "Lines", BarToolCategory.DRAWING, hasMenu = true),
    SHAPES_GROUP("shapes", "Shapes", BarToolCategory.DRAWING, hasMenu = true),
    IMAGE("image", "Image", BarToolCategory.DRAWING),
    STEM_GROUP("stem", "STEM", BarToolCategory.DRAWING, hasMenu = true),
    AXES("axes", "Axes", BarToolCategory.DRAWING),
    PLOT("plot", "Plot", BarToolCategory.DRAWING),
    TABLE("table", "Table", BarToolCategory.DRAWING),
    CIRCUITS_GROUP("circuits", "Circuits", BarToolCategory.DRAWING, hasMenu = true),

    SELECT_GROUP("select", "Select", BarToolCategory.SELECT_PAGE, hasMenu = true),
    HAND("hand", "Hand", BarToolCategory.SELECT_PAGE),
    VERTICAL_SPACE("vspace", "Vertical space", BarToolCategory.SELECT_PAGE),
    GUIDES_GROUP("guides", "Guides", BarToolCategory.SELECT_PAGE, hasMenu = true),

    DIVIDER("divider", "Divider", BarToolCategory.STRUCTURAL),
    ;

    companion object {
        fun byId(raw: String): BarToolItem? =
            entries.firstOrNull { it.id.equals(raw.trim(), ignoreCase = true) || it.name.equals(raw.trim(), ignoreCase = true) }

        val CATALOG_ITEMS: List<BarToolItem> = entries.filter { it != DIVIDER }

        val DEFAULT_TOOLBAR_ITEMS: List<BarToolItem> = listOf(
            PEN, HIGHLIGHTER, ERASER_GROUP, TEXT_GROUP,
            DIVIDER,
            LINES_GROUP, SHAPES_GROUP, IMAGE, STEM_GROUP, CIRCUITS_GROUP,
            DIVIDER,
            SELECT_GROUP, HAND, VERTICAL_SPACE, GUIDES_GROUP,
        )

        val DEFAULT_FOCUS_ITEMS: List<BarToolItem> = listOf(
            PEN, HIGHLIGHTER, ERASER_GROUP, TEXT_GROUP, SELECT_GROUP, HAND,
        )

        const val TOOLBAR_MIN_TOOLS: Int = 1
        const val FOCUS_MIN_TOOLS: Int = 2
        const val FOCUS_MAX_TOOLS: Int = 10
    }
}

/** Toggleable action groups on Row 1 of the desktop Main toolbar. */
enum class ToolbarActionGroup(val id: String, val label: String) {
    SIDEBAR("sidebar", "Sidebar"),
    FILE("file", "File (New / Open / Save / PDF)"),
    HISTORY("history", "Undo / Redo"),
    CLIPBOARD("clipboard", "Clipboard"),
    PAGES("pages", "Pages"),
    AUDIO("audio", "Audio"),
    FOCUS("focus", "Focus mode button"),
    ;

    companion object {
        fun byId(raw: String): ToolbarActionGroup? =
            entries.firstOrNull { it.id.equals(raw.trim(), ignoreCase = true) || it.name.equals(raw.trim(), ignoreCase = true) }
    }
}

/** Pure list sanitization, encoding, and edit helpers shared by Main toolbar and Focus deck. */
internal object BarListOps {

    fun sanitize(
        raw: List<BarToolItem>,
        allowDividers: Boolean,
        minTools: Int,
        maxTools: Int?,
        fallback: List<BarToolItem>,
    ): List<BarToolItem> {
        val seen = mutableSetOf<BarToolItem>()
        val result = mutableListOf<BarToolItem>()
        var toolCount = 0
        for (item in raw) {
            if (item == BarToolItem.DIVIDER) {
                if (!allowDividers || result.isEmpty() || result.last() == BarToolItem.DIVIDER) continue
                result += item
                continue
            }
            if (maxTools != null && toolCount >= maxTools) continue
            if (!seen.add(item)) continue
            result += item
            toolCount++
        }
        while (result.isNotEmpty() && result.last() == BarToolItem.DIVIDER) {
            result.removeAt(result.lastIndex)
        }
        return if (toolCount < minTools) fallback else result
    }

    fun encodeItems(items: List<BarToolItem>): String = items.joinToString(",") { it.id }

    fun decodeItems(
        raw: String?,
        allowDividers: Boolean,
        minTools: Int,
        maxTools: Int?,
        fallback: List<BarToolItem>,
    ): List<BarToolItem> {
        if (raw.isNullOrBlank()) return fallback
        val parsed = raw.split(',').mapNotNull(BarToolItem::byId)
        return sanitize(parsed, allowDividers, minTools, maxTools, fallback)
    }

    fun move(
        items: List<BarToolItem>,
        from: Int,
        to: Int,
        allowDividers: Boolean,
    ): List<BarToolItem> {
        if (from !in items.indices || to !in items.indices || from == to) return items
        val mutable = items.toMutableList()
        val moved = mutable.removeAt(from)
        mutable.add(to, moved)
        return sanitize(mutable, allowDividers, minTools = 0, maxTools = null, fallback = items)
    }

    fun removeAt(
        items: List<BarToolItem>,
        index: Int,
        allowDividers: Boolean,
        minTools: Int,
    ): List<BarToolItem>? {
        if (index !in items.indices) return null
        val target = items[index]
        if (target != BarToolItem.DIVIDER && items.count { it != BarToolItem.DIVIDER } <= minTools) {
            return null
        }
        val mutable = items.toMutableList()
        mutable.removeAt(index)
        return sanitize(mutable, allowDividers, minTools = 0, maxTools = null, fallback = items)
    }

    fun toggle(
        items: List<BarToolItem>,
        item: BarToolItem,
        allowDividers: Boolean,
        minTools: Int,
        maxTools: Int?,
    ): List<BarToolItem>? {
        if (item == BarToolItem.DIVIDER) return null
        val existingIdx = items.indexOf(item)
        if (existingIdx >= 0) {
            return removeAt(items, existingIdx, allowDividers, minTools)
        }
        if (maxTools != null && items.count { it != BarToolItem.DIVIDER } >= maxTools) {
            return null
        }
        return sanitize(items + item, allowDividers, minTools = 0, maxTools = maxTools, fallback = items)
    }

    fun insertDividerAfter(items: List<BarToolItem>, index: Int): List<BarToolItem> {
        if (index !in items.indices || index == items.lastIndex) return items
        if (items[index] == BarToolItem.DIVIDER || items[index + 1] == BarToolItem.DIVIDER) return items
        val mutable = items.toMutableList()
        mutable.add(index + 1, BarToolItem.DIVIDER)
        return mutable
    }
}

/** Persistence slice for desktop Main toolbar items and hidden Row-1 action groups. */
internal class DesktopToolbarStore(
    private val properties: Properties,
    private val save: () -> Unit,
) {
    var items: List<BarToolItem>
        get() = BarListOps.decodeItems(
            raw = properties.getProperty(KEY_TOOLBAR_ITEMS),
            allowDividers = true,
            minTools = BarToolItem.TOOLBAR_MIN_TOOLS,
            maxTools = null,
            fallback = BarToolItem.DEFAULT_TOOLBAR_ITEMS,
        )
        set(value) {
            val clean = BarListOps.sanitize(
                raw = value,
                allowDividers = true,
                minTools = BarToolItem.TOOLBAR_MIN_TOOLS,
                maxTools = null,
                fallback = BarToolItem.DEFAULT_TOOLBAR_ITEMS,
            )
            if (clean == BarToolItem.DEFAULT_TOOLBAR_ITEMS) {
                properties.remove(KEY_TOOLBAR_ITEMS)
            } else {
                properties.setProperty(KEY_TOOLBAR_ITEMS, BarListOps.encodeItems(clean))
            }
            save()
        }

    var hiddenActions: Set<ToolbarActionGroup>
        get() = properties.getProperty(KEY_TOOLBAR_HIDDEN_ACTIONS)
            ?.split(',')
            ?.mapNotNull(ToolbarActionGroup::byId)
            ?.toSet()
            ?: emptySet()
        set(value) {
            if (value.isEmpty()) {
                properties.remove(KEY_TOOLBAR_HIDDEN_ACTIONS)
            } else {
                val encoded = ToolbarActionGroup.entries.filter { it in value }.joinToString(",") { it.id }
                properties.setProperty(KEY_TOOLBAR_HIDDEN_ACTIONS, encoded)
            }
            save()
        }

    companion object {
        const val KEY_TOOLBAR_ITEMS = "interface.toolbarItems"
        const val KEY_TOOLBAR_HIDDEN_ACTIONS = "interface.toolbarHiddenActions"
    }
}

/** Live Compose snapshot state for Main toolbar customization. */
internal class DesktopToolbarState(private val store: DesktopToolbarStore) {
    var items by mutableStateOf(store.items)
        private set

    var hiddenActions by mutableStateOf(store.hiddenActions)
        private set

    val isModified: Boolean
        get() = items != BarToolItem.DEFAULT_TOOLBAR_ITEMS || hiddenActions.isNotEmpty()

    fun isActionVisible(group: ToolbarActionGroup): Boolean = group !in hiddenActions

    fun toggleActionGroup(group: ToolbarActionGroup) {
        val next = if (group in hiddenActions) hiddenActions - group else hiddenActions + group
        hiddenActions = next
        store.hiddenActions = next
    }

    fun toggleItem(item: BarToolItem): Boolean {
        val next = BarListOps.toggle(
            items = items,
            item = item,
            allowDividers = true,
            minTools = BarToolItem.TOOLBAR_MIN_TOOLS,
            maxTools = null,
        ) ?: return false
        items = next
        store.items = next
        return true
    }

    fun moveItem(from: Int, to: Int) {
        val next = BarListOps.move(items, from, to, allowDividers = true)
        if (next == items) return
        items = next
        store.items = next
    }

    fun removeAt(index: Int): Boolean {
        val next = BarListOps.removeAt(items, index, allowDividers = true, minTools = BarToolItem.TOOLBAR_MIN_TOOLS)
            ?: return false
        items = next
        store.items = next
        return true
    }

    fun insertDividerAfter(index: Int) {
        val next = BarListOps.insertDividerAfter(items, index)
        if (next == items) return
        items = next
        store.items = next
    }

    fun resetDefaults() {
        items = BarToolItem.DEFAULT_TOOLBAR_ITEMS
        hiddenActions = emptySet()
        store.items = BarToolItem.DEFAULT_TOOLBAR_ITEMS
        store.hiddenActions = emptySet()
    }

    fun reload() {
        items = store.items
        hiddenActions = store.hiddenActions
    }
}
