package com.mobixournal.ui

/** Width step per ungrouped top-bar tool button (32 dp button + 4 dp gap + breathing room). */
internal const val TOP_BAR_SLOT_STEP_DP = 40f

/** Horizontal padding reserved by the Secondary Toolbar dock capsule. */
internal const val TOP_BAR_DOCK_PAD_DP = 12f

/** Width step per divider hairline inside the Secondary Toolbar. */
internal const val TOP_BAR_DIVIDER_STEP_DP = 10f

/**
 * True when [availableWidthDp] is too narrow to fit [itemCount] separate Secondary Toolbar icons
 * without horizontal scrolling, triggering adaptive family grouping on compact phones.
 */
internal fun shouldCollapseTopBar(availableWidthDp: Float, itemCount: Int): Boolean =
    itemCount > 0 && availableWidthDp > 0f &&
        availableWidthDp < itemCount * TOP_BAR_SLOT_STEP_DP + TOP_BAR_DOCK_PAD_DP

/**
 * Overload taking [items] so divider hairlines count at [TOP_BAR_DIVIDER_STEP_DP] instead of a
 * full button slot.
 */
internal fun shouldCollapseTopBarItems(availableWidthDp: Float, items: List<RailItem>): Boolean {
    val toolCount = items.count { !isDividerId(it.id) }
    val divCount = items.count { isDividerId(it.id) }
    if (toolCount == 0 || availableWidthDp <= 0f) return false
    val needed = toolCount * TOP_BAR_SLOT_STEP_DP + divCount * TOP_BAR_DIVIDER_STEP_DP + TOP_BAR_DOCK_PAD_DP
    return availableWidthDp < needed
}

/**
 * One entry in the Secondary Toolbar dock: either a single [RailItem] slot (kept as-is) or a
 * synthesized [ToolGroup] combining related families when horizontal space is tight.
 */
internal sealed interface CompactTopBarEntry {
    data class Single(val item: RailItem) : CompactTopBarEntry
    data class Group(val group: ToolGroup) : CompactTopBarEntry
}

private val compactShapeTools = mapOf(
    "rectangle" to EditorTool.RECTANGLE,
    "ellipse" to EditorTool.ELLIPSE,
    "triangle" to EditorTool.TRIANGLE,
    "trapezoid" to EditorTool.TRAPEZOID,
    "polygons" to EditorTool.POLYGON,
)

private enum class CompactFamily(val id: String, val label: String) {
    LINES("compact_lines", "Lines & Arrows"),
    SHAPES("compact_shapes", "Shapes"),
    MATH("compact_math", "Axes & Graphs"),
    CIRCUITS("compact_circuits", "Circuits"),
}

private fun familyOf(item: RailItem): CompactFamily? = when (item.id) {
    "line", "arrow" -> CompactFamily.LINES
    in compactShapeTools -> CompactFamily.SHAPES
    "axis", "graph" -> CompactFamily.MATH
    "circuit", "circuit_active" -> CompactFamily.CIRCUITS
    else -> null
}

internal val CompactTopBarEntry.id: String
    get() = when (this) {
        is CompactTopBarEntry.Single -> item.id
        is CompactTopBarEntry.Group -> group.id
    }

/** Anchor each compact group at its first visible member and keep saved order inside the menu. */
internal fun compactTopBarEntries(items: List<RailItem>): List<CompactTopBarEntry> {
    val tools = items.filterNot { isDividerId(it.id) }
    val membersByFamily = tools.groupBy(::familyOf)
    return tools.mapNotNull { item ->
        val family = familyOf(item) ?: return@mapNotNull CompactTopBarEntry.Single(item)
        val members = membersByFamily.getValue(family)
        when {
            members.size == 1 -> CompactTopBarEntry.Single(item)
            item == members.first() -> CompactTopBarEntry.Group(compactGroup(family, members))
            else -> null
        }
    }
}

private fun compactGroup(family: CompactFamily, members: List<RailItem>): ToolGroup {
    val rows = if (family == CompactFamily.CIRCUITS) {
        members.mapNotNull { secondaryToolGroup(it.id) }.flatMap { pickerRows(it.pickerLayout, it.tools) }
    } else {
        members.flatMap { compactTools(it.id) }.chunked(PICKER_ROW_SIZE)
    }
    return ToolGroup(family.id, family.label, rows.flatten(), rows)
}

private fun compactTools(id: String): List<EditorTool> = when (id) {
    "line" -> listOf(EditorTool.LINE, EditorTool.SPLINE)
    "arrow" -> listOf(EditorTool.ARROW, EditorTool.DOUBLE_ARROW, EditorTool.DIMENSION)
    "axis" -> listOf(EditorTool.COORDINATE_AXIS)
    "graph" -> listOf(EditorTool.PLOT)
    else -> listOf(compactShapeTools.getValue(id))
}
