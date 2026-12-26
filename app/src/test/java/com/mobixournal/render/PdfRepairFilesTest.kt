package com.mobixournal.render

import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PdfRepairFilesTest {

    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun `concurrent publishRepairedFile calls never collide or leave part files`() {
        val dir = File(temp.root, "repairs")
        val payload = "%PDF-1.4 repaired content".toByteArray()
        val threads = 8
        val start = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(threads)
        try {
            val futures = (0 until threads).map {
                pool.submit<File?> {
                    start.await(5, TimeUnit.SECONDS)
                    PdfRepairFiles.publishRepairedFile(dir, "samekey") { tmp ->
                        tmp.writeBytes(payload)
                        Thread.sleep(10)
                    }
                }
            }
            start.countDown()
            val results = futures.map { it.get(10, TimeUnit.SECONDS) }
            results.forEach { file ->
                assertNotNull("every concurrent caller gets a valid published file", file)
                assertTrue(file!!.isFile)
                assertEquals(String(payload), file.readText())
            }
            val leftovers = dir.listFiles().orEmpty().filter { it.name.endsWith(".part") }
            assertTrue("no leftover .part temp files: $leftovers", leftovers.isEmpty())
        } finally {
            pool.shutdownNow()
        }
    }
}
