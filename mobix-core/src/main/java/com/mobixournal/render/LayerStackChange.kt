package com.mobixournal.render

/** Rebase view state after one successful edit of a page's layer stack. */
sealed interface LayerStackChange {
    fun survivingIndex(index: Int): Int?

    fun activeIndex(previous: Int, previousCount: Int, nextCount: Int): Int {
        val active = previous.takeIf { it in 0 until previousCount } ?: (previousCount - 1)
        if (this is Added) return nextCount - 1
        if (this is Removed && mergedDown && active == index) return index - 1
        return survivingIndex(active)?.takeIf { it in 0 until nextCount } ?: (nextCount - 1)
    }

    data object Added : LayerStackChange {
        override fun survivingIndex(index: Int): Int = index
    }

    data class Removed(val index: Int, val mergedDown: Boolean = false) : LayerStackChange {
        override fun survivingIndex(index: Int): Int? = LayerOps.indexAfterRemoval(index, this.index)
    }

    data class Moved(val from: Int, val to: Int) : LayerStackChange {
        override fun survivingIndex(index: Int): Int = LayerOps.indexAfterMove(index, from, to)
    }
}
