package com.mobixournal.render

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * **One walk per source revision**, and never more running than the pool has threads.
 *
 * These are the costs a mirrored document used to pay twice and a burst of opens could pay all at once:
 * a request for a file already being read must join that read, a second file must wait for a free worker,
 * and new bytes must never be answered from the walk that was reading the old ones. None of it is visible
 * in the words the canvas ends up with, so each claim is counted here instead.
 */
class PdfAnalysisJobsTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun file(name: String) = File(temp.root, name).apply { writeText("%PDF-1.7 test") }

    private fun emptyText(): PdfTextIndex = PdfTextIndex(emptyList())

    @Test
    fun aBrokenReadAnswersItsReasonInsteadOfLookingLikeAScan() {
        // A PDF that parses and holds no words (a scan) and one whose read broke used to answer the same
        // empty layers, so the slot told both readers their document had no text. The failure travels now.
        val answered = CountDownLatch(1)
        val jobs = PdfAnalysisJobs(
            readText = { throw IllegalStateException("the file is locked") },
            readOutline = { PdfOutline.EMPTY },
        )
        var failure: String? = null
        jobs.request(file("broken.pdf")) { result ->
            failure = result.failure
            assertFalse("a failed read still answers, so the indexing state ends", result.text.hasAnyText)
            answered.countDown()
        }
        assertTrue(answered.await(5, TimeUnit.SECONDS))
        assertEquals("the file is locked", failure)
    }

    @Test
    fun aScannedFileReadsCleanlyAndClaimsNoFailure() {
        val answered = CountDownLatch(1)
        val jobs = PdfAnalysisJobs(
            readText = { emptyText() },
            readOutline = { PdfOutline.EMPTY },
        )
        var failure: String? = "unset"
        jobs.request(file("scan.pdf")) { result ->
            failure = result.failure
            answered.countDown()
        }
        assertTrue(answered.await(5, TimeUnit.SECONDS))
        assertEquals("a scan is not a failure", null, failure)
    }

    @Test
    fun twoRequestsForOneFileShareOneWalk() {
        val walked = CountDownLatch(1)
        val release = CountDownLatch(1)
        val walks = AtomicInteger()
        val answered = CountDownLatch(2)
        val jobs = PdfAnalysisJobs(
            readText = {
                walks.incrementAndGet()
                walked.countDown()
                release.await(5, TimeUnit.SECONDS)
                emptyText()
            },
            readOutline = { PdfOutline.EMPTY },
        )
        val source = file("shared.pdf")

        jobs.request(source) {
            assertEquals("the answer belongs to these bytes", source.absolutePath, it.key.substringBefore('|'))
            answered.countDown()
        }
        // The first walk is inside the stripper now; the second view of the same file arrives while it runs.
        assertTrue("the walk started", walked.await(5, TimeUnit.SECONDS))
        jobs.request(source) { answered.countDown() }
        release.countDown()

        assertTrue("both callers were answered", answered.await(5, TimeUnit.SECONDS))
        assertEquals("one walk, not two", 1, walks.get())
    }

    @Test
    fun aSecondFileWaitsForAFreeWorkerInsteadOfAddingOne() {
        val inFlight = AtomicInteger()
        val most = AtomicInteger()
        val answered = CountDownLatch(2)
        val jobs = PdfAnalysisJobs(
            readText = {
                val now = inFlight.incrementAndGet()
                most.accumulateAndGet(now) { a, b -> maxOf(a, b) }
                try {
                    // Long enough for the second file to be submitted while this one holds the only worker.
                    Thread.sleep(60)
                    emptyText()
                } finally {
                    inFlight.decrementAndGet()
                }
            },
            readOutline = { PdfOutline.EMPTY },
            workers = 1,
        )

        jobs.request(file("first.pdf")) { answered.countDown() }
        jobs.request(file("second.pdf")) { answered.countDown() }

        assertTrue("both were answered", answered.await(10, TimeUnit.SECONDS))
        assertEquals("one walk at a time on one worker", 1, most.get())
    }

    @Test
    fun rewrittenBytesAreANewRevisionAndAreWalkedAgain() {
        val walks = AtomicInteger()
        val jobs = PdfAnalysisJobs(
            readText = { walks.incrementAndGet(); emptyText() },
            readOutline = { PdfOutline.EMPTY },
        )
        val source = file("rewritten.pdf")

        val first = CountDownLatch(1)
        jobs.request(source) { first.countDown() }
        assertTrue(first.await(5, TimeUnit.SECONDS))

        // A merge or a re-import writes new bytes: the length changes, so the key does too.
        source.appendText("more")
        val second = CountDownLatch(1)
        jobs.request(source) { second.countDown() }
        assertTrue(second.await(5, TimeUnit.SECONDS))

        assertEquals("the old bytes' answer was not reused", 2, walks.get())
    }

    @Test
    fun aHalfAlreadyKnownIsNotWalkedAgain() {
        val outlines = AtomicInteger()
        val jobs = PdfAnalysisJobs(
            readText = { emptyText() },
            readOutline = { outlines.incrementAndGet(); PdfOutline.EMPTY },
        )
        val answered = CountDownLatch(1)

        jobs.request(file("half.pdf"), text = emptyText()) { answered.countDown() }

        assertTrue(answered.await(5, TimeUnit.SECONDS))
        assertEquals("the cached text was used and only the outline read", 1, outlines.get())
    }

    @Test
    fun pageFirstExtractionPublishesPriorityPageBeforeFullCompletion() {
        val source = File(temp.root, "multi.pdf")
        com.tom_roush.pdfbox.pdmodel.PDDocument().use { doc ->
            repeat(4) { i ->
                val page = com.tom_roush.pdfbox.pdmodel.PDPage(com.tom_roush.pdfbox.pdmodel.common.PDRectangle(595f, 842f))
                doc.addPage(page)
                com.tom_roush.pdfbox.pdmodel.PDPageContentStream(doc, page).use { cs ->
                    cs.beginText()
                    cs.setFont(com.tom_roush.pdfbox.pdmodel.font.PDType1Font.HELVETICA, 12f)
                    cs.newLineAtOffset(72f, 700f)
                    cs.showText("WordPage$i")
                    cs.endText()
                }
            }
            doc.save(source)
        }
        val partialReady = CountDownLatch(1)
        val completed = CountDownLatch(1)
        var partialSawPriorityPage = false
        var finishedResult: PdfAnalysisJobs.Result? = null
        val jobs = PdfAnalysisJobs()
        jobs.request(
            file = source,
            priorityPage = 2,
            onPartialText = { partial ->
                partialSawPriorityPage = partial.isPageLoaded(2) && partial.words(2).singleOrNull()?.text == "WordPage2"
                partialReady.countDown()
            },
            onDone = { result ->
                finishedResult = result
                completed.countDown()
            },
        )
        assertTrue(partialReady.await(5, TimeUnit.SECONDS))
        assertTrue("priority page 2 was ready immediately on partial callback", partialSawPriorityPage)
        assertTrue(completed.await(5, TimeUnit.SECONDS))
        assertEquals(null, finishedResult?.failure)
        assertEquals("WordPage0", finishedResult?.text?.words(0)?.singleOrNull()?.text)
        assertEquals("WordPage3", finishedResult?.text?.words(3)?.singleOrNull()?.text)
    }
}
