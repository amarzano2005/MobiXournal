package com.mobixournal.render

import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MlKitInkEngineListenerTest {

    @Test
    fun `removed listener is not called and notify dispatches via mainDispatcher`() {
        MlKitInkEngine.resetModelReadyForTest()
        val dispatchedOnThread = AtomicReference<String>()
        val keptCalls = AtomicInteger()
        val removedCalls = AtomicInteger()
        val kept = { keptCalls.incrementAndGet(); Unit }
        val removed = { removedCalls.incrementAndGet(); Unit }
        try {
            MlKitInkEngine.mainDispatcher = { block ->
                dispatchedOnThread.set("main-dispatcher")
                block()
            }
            MlKitInkEngine.addOnModelReadyListener(kept)
            MlKitInkEngine.addOnModelReadyListener(removed)
            MlKitInkEngine.removeOnModelReadyListener(removed)

            val bg = Executors.newSingleThreadExecutor()
            try {
                bg.submit { MlKitInkEngine.notifyModelReadyForTest() }.get(5, TimeUnit.SECONDS)
            } finally {
                bg.shutdownNow()
            }

            assertEquals("main-dispatcher", dispatchedOnThread.get())
            assertEquals(1, keptCalls.get())
            assertEquals(0, removedCalls.get())
            assertTrue(keptCalls.get() == 1)
        } finally {
            MlKitInkEngine.resetModelReadyForTest()
        }
    }
}
