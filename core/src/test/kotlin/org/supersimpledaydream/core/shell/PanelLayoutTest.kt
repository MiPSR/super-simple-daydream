package org.supersimpledaydream.core.shell

private fun assertTrue(condition: Boolean, message: String) {
    if (!condition) throw AssertionError(message)
}

fun runPanelLayoutTests() {
    emptyPanelHasDock()
    entriesStackAndHitTest()
    dockDoesNotOverlapEntries()
    outsideIsNotHit()
    scrollsThroughApps()
    println("  panel:   5 tests passed")
}

private fun emptyPanelHasDock() {
    val layout = buildPanelLayout(emptyList(), 1024f, 1024f)
    assertTrue(layout.entries.isEmpty(), "no entries")
    assertTrue(layout.dock.width > 0f && layout.dock.height > 0f, "dock has size")
    assertTrue(layout.recenter.right < layout.lock.left, "recenter left of lock")
    assertTrue(layout.lock.right < layout.exit.left, "lock left of exit")
}

private fun entriesStackAndHitTest() {
    val layout = buildPanelLayout(listOf("a" to "App A", "b" to "App B"), 1024f, 1024f)
    assertTrue(layout.entries.size == 2, "two entries")
    val first = layout.entries[0].rect
    val second = layout.entries[1].rect
    assertTrue(first.bottom < second.top, "entries stack downwards")

    val hit = layout.hitTest(first.left + 1f, first.top + 1f)
    assertTrue(hit?.id == "a", "hit first entry, got ${hit?.id}")

    val gap = layout.hitTest(first.left + 1f, first.bottom + 1f)
    assertTrue(gap == null, "gap is not a hit")
}

private fun dockDoesNotOverlapEntries() {
    val layout = buildPanelLayout((1..8).map { "$it" to "App $it" }, 1024f, 1024f)
    val last = layout.entries.last().rect
    assertTrue(last.bottom <= layout.dock.top, "entries stop before the dock")
}

private fun outsideIsNotHit() {
    val layout = buildPanelLayout(listOf("a" to "App A"), 1024f, 1024f)
    assertTrue(layout.hitTest(-10f, -10f) == null, "outside panel")
    assertTrue(layout.hitTest(512f, layout.dock.top + 5f) == null, "dock is not an app")
}

private fun scrollsThroughApps() {
    val apps = (1..20).map { "$it" to "App $it" }
    val first = buildPanelLayout(apps, 1024f, 1024f)
    assertTrue(first.maxRows in 1..19, "some rows visible, got ${first.maxRows}")
    assertTrue(!first.canScrollUp && first.canScrollDown, "at top")

    val scrolled = buildPanelLayout(apps, 1024f, 1024f, scrollOffset = 1)
    assertTrue(scrolled.entries.first().id == "2", "offset skips first")

    val last = buildPanelLayout(apps, 1024f, 1024f, scrollOffset = 999)
    assertTrue(!last.canScrollDown, "clamped at the end")
}
