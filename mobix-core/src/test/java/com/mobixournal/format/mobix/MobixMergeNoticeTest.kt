package com.mobixournal.format.mobix

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MobixMergeNoticeTest {

    private fun dummyDoc(): MobixDocument =
        MobixDocument.of(com.mobixournal.format.model.Document(), appVersion = "2.7.2", nowMillis = 1L)

    @Test
    fun `format returns null when no remote changes were merged`() {
        val result = MobixMergeResult(
            mergedDocument = dummyDoc(),
            adoptedRemotePages = 0,
            adoptedLocalPages = 2,
            unchangedPages = 3,
            elementMergedPages = 0,
            mergedElementCount = 0,
        )
        assertNull(MobixMergeNotice.format(result))
    }

    @Test
    fun `format describes adopted and element-merged counts concisely`() {
        val doc = dummyDoc()
        assertEquals(
            "Sync conflict resolved: 2 remote page(s) adopted.",
            MobixMergeNotice.format(MobixMergeResult(doc, 2, 0, 1, 0, 0)),
        )
        assertEquals(
            "Sync conflict resolved: 1 page(s) merged at element level.",
            MobixMergeNotice.format(MobixMergeResult(doc, 0, 0, 1, 1, 4)),
        )
        assertEquals(
            "Sync conflict resolved: 2 remote page(s) adopted, 1 page(s) merged at element level.",
            MobixMergeNotice.format(MobixMergeResult(doc, 2, 1, 0, 1, 5)),
        )
    }
}
