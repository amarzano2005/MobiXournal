package com.mobixournal.render

/** Resolves a flattened drop to a sibling move, carrying descendants without reparenting them. */
class OutlineDragOrder(rows: List<OutlineRow>) {
    private val positions = rows.withIndex().associate { it.value.id to it.index }
    private val siblings = HashMap<String, List<String>>()

    init {
        val ancestors = ArrayList<OutlineRow>()
        val groups = LinkedHashMap<String?, MutableList<String>>()
        for (row in rows) {
            while (ancestors.isNotEmpty() && ancestors.last().depth >= row.depth) ancestors.removeAt(ancestors.lastIndex)
            groups.getOrPut(ancestors.lastOrNull()?.id) { ArrayList() }.add(row.id)
            ancestors.add(row)
        }
        for (group in groups.values) for (id in group) siblings[id] = group
    }

    data class Move(val id: String, val targetId: String, val delta: Int)

    /** Visual anchor in [shown] where the insertion line should appear (`after = false` top, `true` bottom). */
    data class InsertionAnchor(val rowId: String, val after: Boolean)

    fun move(from: String, over: String): Move? {
        val group = siblings[from] ?: return null
        val position = positions[over] ?: return null
        val target = group.indexOfLast { positions.getValue(it) <= position }.coerceAtLeast(0)
        val delta = target - group.indexOf(from)
        return if (delta == 0) null else Move(from, group[target], delta)
    }

    /** Resolves which visible row edge (`after = false` top vs `after = true` bottom) shows the drop line. */
    fun insertionAnchor(shown: List<OutlineRow>, move: Move): InsertionAnchor {
        if (move.delta < 0) return InsertionAnchor(move.targetId, after = false)
        val targetIdx = shown.indexOfFirst { it.id == move.targetId }
        if (targetIdx < 0) return InsertionAnchor(move.targetId, after = true)
        val targetDepth = shown[targetIdx].depth
        var endIdx = targetIdx
        while (endIdx + 1 < shown.size && shown[endIdx + 1].depth > targetDepth) {
            endIdx++
        }
        return InsertionAnchor(shown[endIdx].id, after = true)
    }
}
