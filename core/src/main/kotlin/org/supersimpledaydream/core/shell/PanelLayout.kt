package org.supersimpledaydream.core.shell

/** Rectangle in panel texture pixels, origin top-left. */
data class UiRect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top

    fun contains(x: Float, y: Float): Boolean = x in left..right && y in top..bottom

    fun inset(dx: Float, dy: Float) = UiRect(left + dx, top + dy, right - dx, bottom - dy)
}

data class PanelEntry(val id: String, val label: String, val rect: UiRect)

data class PanelLayout(
    val width: Float,
    val height: Float,
    val panel: UiRect,
    val entries: List<PanelEntry>,
    val dock: UiRect,
    val recenter: UiRect,
    val lock: UiRect,
    val exit: UiRect,
    val scrollOffset: Int,
    val maxRows: Int,
    val totalApps: Int,
) {
    val canScrollUp: Boolean get() = scrollOffset > 0
    val canScrollDown: Boolean get() = scrollOffset + maxRows < totalApps

    fun hitTest(x: Float, y: Float): PanelEntry? = entries.firstOrNull { it.rect.contains(x, y) }
}

/**
 * Lays out the launcher panel in texture pixels.
 *
 * The same layout drives drawing and hit testing, so what you see is what you
 * can click. Entries are clipped above the dock and paged with [scrollOffset].
 */
fun buildPanelLayout(
    apps: List<Pair<String, String>>,
    width: Float,
    height: Float,
    scrollOffset: Int = 0,
): PanelLayout {
    val margin = width * 0.06f
    val panel = UiRect(margin, margin, width - margin, height - margin)
    val inner = panel.inset(width * 0.04f, width * 0.04f)

    val titleHeight = height * 0.08f
    val rowHeight = height * 0.075f
    val rowGap = height * 0.012f
    val dockHeight = height * 0.1f
    val dock = UiRect(inner.left, inner.bottom - dockHeight, inner.right, inner.bottom)

    val dockGap = width * 0.03f
    val dockButtonWidth = (dock.width - dockGap * 4f) / 3f
    val recenter = UiRect(dock.left + dockGap, dock.top + dockGap, dock.left + dockGap + dockButtonWidth, dock.bottom - dockGap)
    val lock = UiRect(recenter.right + dockGap, recenter.top, recenter.right + dockGap + dockButtonWidth, recenter.bottom)
    val exit = UiRect(lock.right + dockGap, recenter.top, lock.right + dockGap + dockButtonWidth, recenter.bottom)

    val listTop = inner.top + titleHeight
    val listBottom = dock.top - rowGap
    val maxRows = if (rowHeight <= 0f) {
        0
    } else {
        (((listBottom - listTop) + rowGap) / (rowHeight + rowGap)).toInt().coerceAtLeast(0)
    }
    val offset = scrollOffset.coerceIn(0, maxOf(0, apps.size - maxRows))

    var top = listTop
    val entries = apps.drop(offset).take(maxRows).map { (id, label) ->
        val rect = UiRect(inner.left, top, inner.right, top + rowHeight)
        top += rowHeight + rowGap
        PanelEntry(id = id, label = label, rect = rect)
    }

    return PanelLayout(
        width = width,
        height = height,
        panel = panel,
        entries = entries,
        dock = dock,
        recenter = recenter,
        lock = lock,
        exit = exit,
        scrollOffset = offset,
        maxRows = maxRows,
        totalApps = apps.size,
    )
}
