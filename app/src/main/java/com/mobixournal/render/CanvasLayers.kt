package com.mobixournal.render

internal fun DrawingSurfaceView.updateLayerVisibility(page: Int, layer: Int, hidden: Boolean) {
    val previous = hiddenLayers[page].orEmpty()
    val next = if (hidden) previous + layer else previous - layer
    if (next.isEmpty()) hiddenLayers.remove(page) else hiddenLayers[page] = next
}

internal fun DrawingSurfaceView.rebaseLayerView(page: Int, change: LayerStackChange) {
    val hidden = hiddenLayers.remove(page).orEmpty().mapNotNull(change::survivingIndex).toSet()
    if (hidden.isNotEmpty()) hiddenLayers[page] = hidden
    if (change != LayerStackChange.Added && selection?.pageIndex == page) {
        selection = null
        onSelectionChanged?.invoke(false)
    }
}
