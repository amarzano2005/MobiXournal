package com.mobixournal.desktop

import com.mobixournal.desktop.io.SingleInstanceBridge
import com.mobixournal.desktop.io.SingleInstanceResult
import java.io.BufferedWriter
import java.io.File
import java.io.OutputStreamWriter
import java.net.InetAddress
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SingleInstanceBridgeTest {

    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun `secondary forwards file path with spaces and unicode to running primary`() {
        val home = temp.newFolder("home-spaces")
        val primary = SingleInstanceBridge.acquire(homeDir = home, file = null) as SingleInstanceResult.Primary
        try {
            val received = CopyOnWriteArrayList<File?>()
            val latch = CountDownLatch(1)
            primary.attachHandler { file ->
                received += file
                latch.countDown()
            }
            val notebook = File(temp.root, "Appunti di analisi — lezione 04.mobix")
            val secondary = SingleInstanceBridge.acquire(homeDir = home, file = notebook)
            assertEquals(SingleInstanceResult.Forwarded, secondary)
            assertTrue("primary should receive forwarded file", latch.await(3, TimeUnit.SECONDS))
            assertEquals(listOf<File?>(notebook.absoluteFile), received.map { it?.absoluteFile })
        } finally {
            primary.close()
        }
    }

    @Test
    fun `secondary with no file sends focus signal to running primary`() {
        val home = temp.newFolder("home-focus")
        val primary = SingleInstanceBridge.acquire(homeDir = home, file = null) as SingleInstanceResult.Primary
        try {
            val received = CopyOnWriteArrayList<File?>()
            val latch = CountDownLatch(1)
            primary.attachHandler { file ->
                received += file
                latch.countDown()
            }
            val secondary = SingleInstanceBridge.acquire(homeDir = home, file = null)
            assertEquals(SingleInstanceResult.Forwarded, secondary)
            assertTrue("primary should receive focus signal", latch.await(3, TimeUnit.SECONDS))
            assertEquals(1, received.size)
            assertNull(received.first())
        } finally {
            primary.close()
        }
    }

    @Test
    fun `requests arriving before handler attachment are buffered and drained in order`() {
        val home = temp.newFolder("home-buffer")
        val primary = SingleInstanceBridge.acquire(homeDir = home, file = null) as SingleInstanceResult.Primary
        try {
            val first = File(temp.root, "first.xopp")
            val second = File(temp.root, "second.pdf")
            assertEquals(SingleInstanceResult.Forwarded, SingleInstanceBridge.acquire(homeDir = home, file = first))
            assertEquals(SingleInstanceResult.Forwarded, SingleInstanceBridge.acquire(homeDir = home, file = second))

            val drained = mutableListOf<File?>()
            primary.attachHandler { drained += it }
            assertEquals(listOf(first.absoluteFile, second.absoluteFile), drained.map { it?.absoluteFile })
        } finally {
            primary.close()
        }
    }

    @Test
    fun `connection with wrong secret token is rejected and never reaches handler`() {
        val home = temp.newFolder("home-token")
        val primary = SingleInstanceBridge.acquire(homeDir = home, file = null) as SingleInstanceResult.Primary
        try {
            val received = CopyOnWriteArrayList<File?>()
            primary.attachHandler { received += it }
            val port = File(home, SingleInstanceBridge.PORT_FILE).readLines(StandardCharsets.UTF_8).first().trim().toInt()
            Socket(InetAddress.getLoopbackAddress(), port).use { socket ->
                val writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8))
                writer.write("deadbeef")
                writer.newLine()
                writer.write("OPEN\t${File(temp.root, "evil.mobix").absolutePath}")
                writer.newLine()
                writer.flush()
            }
            Thread.sleep(150)
            assertTrue("unauthenticated request must be ignored", received.isEmpty())
        } finally {
            primary.close()
        }
    }

    @Test
    fun `closing primary releases lock so next launch becomes primary`() {
        val home = temp.newFolder("home-reacquire")
        val first = SingleInstanceBridge.acquire(homeDir = home, file = null) as SingleInstanceResult.Primary
        first.close()
        val second = SingleInstanceBridge.acquire(homeDir = home, file = null)
        assertTrue("second launch should become primary after first closes", second is SingleInstanceResult.Primary)
        (second as SingleInstanceResult.Primary).close()
    }
}
