package com.mobixournal.format.mobix

import java.io.File
import java.io.InputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PagePrefetcherTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun notebook(pages: Int = 20): File {
        val file = File(temp.root, "prefetch-$pages.mobix")
        SyntheticNotebook.write(file, SyntheticNotebook.pages(pages))
        return file
    }

    @Test
    fun `prefetch warms requested pages asynchronously and skips already cached pages`() {
        val tracked = TrackedEntrySource(MobixEntrySource.fromFile(notebook(20)))
        val reader = MobixPagedReader(tracked, cacheBudget = 12)
        val source = PageSource.of(reader)
        try {
            // Materialise page 1 synchronously first.
            reader.getPage(1)
            val before1 = tracked.inflateCount(SyntheticNotebook.entryOf(1))
            assertEquals(1, before1)

            // Ask prefetcher to warm pages 0, 1 (already cached), 2, 3, and out-of-range indices.
            source.prefetch(listOf(-1, 0, 1, 2, 3, 999))

            val deadline = System.currentTimeMillis() + 5_000L
            while (System.currentTimeMillis() < deadline &&
                (!reader.isPageMaterialized(0) || !reader.isPageMaterialized(2) || !reader.isPageMaterialized(3))
            ) {
                Thread.sleep(10)
            }
            assertTrue("page 0 warmed", reader.isPageMaterialized(0))
            assertTrue("page 2 warmed", reader.isPageMaterialized(2))
            assertTrue("page 3 warmed", reader.isPageMaterialized(3))
            assertEquals("already cached page 1 not re-inflated", 1, tracked.inflateCount(SyntheticNotebook.entryOf(1)))
            assertEquals(1, tracked.inflateCount(SyntheticNotebook.entryOf(0)))
            assertEquals(1, tracked.inflateCount(SyntheticNotebook.entryOf(2)))
            assertEquals(1, tracked.inflateCount(SyntheticNotebook.entryOf(3)))
        } finally {
            source.close()
        }
    }

    @Test
    fun `prefetch coalesces superseded windows and closes cleanly`() {
        val page2Entered = CountDownLatch(1)
        val releasePage2 = CountDownLatch(1)
        val page3Inflated = AtomicBoolean(false)
        val base = MobixEntrySource.fromFile(notebook(20))
        val gated = object : MobixEntrySource {
            override val entryNames: Set<String> get() = base.entryNames
            override fun storedSizes(name: String): MobixStoredSize? = base.storedSizes(name)
            override fun openEntry(name: String): InputStream? {
                if (name == SyntheticNotebook.entryOf(2)) {
                    page2Entered.countDown()
                    releasePage2.await(5, TimeUnit.SECONDS)
                }
                if (name == SyntheticNotebook.entryOf(3)) {
                    page3Inflated.set(true)
                }
                return base.openEntry(name)
            }
            override fun close() = base.close()
        }
        val reader = MobixPagedReader(gated, cacheBudget = 12)
        val prefetcher = PagePrefetcher(reader)
        try {
            // Start window [2, 3, 4]; worker blocks while decoding page 2.
            prefetcher.request(intArrayOf(2, 3, 4))
            assertTrue("worker entered page 2", page2Entered.await(5, TimeUnit.SECONDS))

            // Supersede window before page 3 runs.
            prefetcher.request(intArrayOf(10, 11))
            releasePage2.countDown()

            val deadline = System.currentTimeMillis() + 5_000L
            while (System.currentTimeMillis() < deadline &&
                (!reader.isPageMaterialized(10) || !reader.isPageMaterialized(11))
            ) {
                Thread.sleep(10)
            }
            assertTrue("new window page 10 warmed", reader.isPageMaterialized(10))
            assertTrue("new window page 11 warmed", reader.isPageMaterialized(11))
            assertFalse("superseded page 3 skipped", page3Inflated.get())
        } finally {
            prefetcher.close()
            reader.close()
        }
    }

    @Test
    fun `closing prefetcher before work starts is safe and idempotent`() {
        val reader = MobixPagedReader(MobixEntrySource.fromFile(notebook(5)))
        val calls = AtomicInteger(0)
        val prefetcher = PagePrefetcher(reader)
        prefetcher.close()
        prefetcher.close()
        prefetcher.request(intArrayOf(0, 1, 2))
        Thread.sleep(30)
        assertFalse(reader.isPageMaterialized(0))
        assertEquals(0, calls.get())
        reader.close()
    }

    @Test
    fun `default cache budget is raised to 12`() {
        assertEquals(12, MobixPagedReader.DEFAULT_CACHE_BUDGET)
    }
}
