package com.polaris.browser

import org.junit.Assert.*
import org.junit.Test

class DownloadHistoryTest {
    private fun row(id: Long, phase: DownloadPhase, system: Boolean = false) =
        DownloadRow(Dl(id, if (system) id + 100 else 0, "test", "", "", 0), phase, phase.name)

    @Test fun clearLeavesPendingActiveRecoveringAndUnknownAlone() {
        for (system in listOf(false, true)) {
            val rows = DownloadPhase.entries.mapIndexed { i, phase -> row(i.toLong(), phase, system) }
            assertEquals(setOf(DownloadPhase.FINISHED, DownloadPhase.FAILED, DownloadPhase.MISSING),
                clearableIds(rows).map { rows[it.toInt()].phase }.toSet())
        }
    }

    @Test fun clearCoversMoreThanTheOldLimitAndCannotRemoveNewFiles() {
        val rows = (1L..1050L).map { row(it, DownloadPhase.FINISHED) }.toMutableList()
        rows.add(row(1051, DownloadPhase.ACTIVE))
        val confirmed = clearableIds(rows)
        rows.add(row(1052, DownloadPhase.FINISHED))
        rows.removeAll { it.file.id in confirmed }
        assertEquals(listOf(1051L, 1052L), rows.map { it.file.id })
    }

    @Test fun staleProgressCannotResurrectDeletedRowsOrChangeTheirNeighbours() {
        val a = row(1, DownloadPhase.ACTIVE)
        val b = row(2, DownloadPhase.ACTIVE)
        val c = row(3, DownloadPhase.FINISHED)
        val rows = mutableListOf(b, c)
        val changes = mutableListOf<Int>()
        applyProgress(rows, listOf(a, b.copy(status = "50%"), c.copy(status = "stale"))) { i, _ -> changes.add(i) }
        assertEquals(listOf(0), changes)
        assertEquals(listOf(b.copy(status = "50%"), c), rows)
    }

    @Test fun progressStopsWhenLastJobFinishes() {
        val checking = row(7, DownloadPhase.CHECKING)
        val rows = mutableListOf(checking)
        applyProgress(rows, listOf(checking)) { _, _ -> fail("Identical update") }
        assertTrue(clearableIds(rows).isEmpty())
        applyProgress(rows, listOf(row(7, DownloadPhase.FINISHED))) { _, _ -> }
        assertFalse(rows.any { it.phase.live })
        assertEquals(setOf(7L), clearableIds(rows))
    }
}
