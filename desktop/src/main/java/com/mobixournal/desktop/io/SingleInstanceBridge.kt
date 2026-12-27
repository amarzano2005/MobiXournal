package com.mobixournal.desktop.io

import com.mobixournal.desktop.settings.DesktopHome
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.channels.OverlappingFileLockException
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.ArrayDeque
import java.util.concurrent.atomic.AtomicBoolean

/** Outcome of [SingleInstanceBridge.acquire]: either forwarded to a running window or owning primary. */
sealed interface SingleInstanceResult {
    /** Request was delivered to the already-running MobiXournal instance; this process should exit. */
    data object Forwarded : SingleInstanceResult

    /** This process is the primary window instance (or a fail-open fallback when IPC could not start). */
    class Primary internal constructor(
        private val lock: FileLock?,
        private val channel: FileChannel?,
        private val server: ServerSocket?,
        private val portFile: File?,
    ) : SingleInstanceResult, AutoCloseable {

        private val closed = AtomicBoolean(false)
        private val pending = ArrayDeque<File?>()
        private var handler: ((File?) -> Unit)? = null
        private val hasPending = AtomicBoolean(false)

        /** Attach or detach the UI callback; any queued launch requests drain immediately in FIFO order. */
        @Synchronized
        fun attachHandler(next: ((File?) -> Unit)?) {
            handler = next
            if (next != null) {
                while (pending.isNotEmpty()) {
                    next(pending.removeFirst())
                }
                hasPending.set(false)
            }
        }

        internal fun dispatch(file: File?) {
            val target: ((File?) -> Unit)?
            synchronized(this) {
                target = handler
                if (target == null) {
                    pending.addLast(file)
                    hasPending.set(true)
                }
            }
            target?.invoke(file)
        }

        override fun close() {
            if (!closed.compareAndSet(false, true)) return
            runCatching { server?.close() }
            runCatching { portFile?.delete() }
            runCatching { lock?.release() }
            runCatching { channel?.close() }
        }
    }
}

/**
 * Single-instance loopback IPC bridge for Desktop MobiXournal.
 *
 * Uses an OS-level [FileLock] on `instance.lock` plus a loopback-only authenticated [ServerSocket]
 * whose ephemeral port and random token are written atomically to `instance.port` under
 * [DesktopHome.dir]. When a second launch opens a `.mobix`, `.pmobix`, `.xopp`, or `.pdf` file
 * (or passes no path), the path is forwarded to the running instance so it opens as a new tab (or
 * focuses an already-open tab) and raises the window instead of spawning a second executable.
 */
internal object SingleInstanceBridge {
    const val NEW_WINDOW_FLAG = "--new-window"
    internal const val LOCK_FILE = "instance.lock"
    internal const val PORT_FILE = "instance.port"
    private const val CMD_OPEN = "OPEN"
    private const val CMD_FOCUS = "FOCUS"
    private const val ACK_OK = "OK"
    private const val SOCKET_TIMEOUT_MS = 1500
    private const val FORWARD_RETRIES = 25
    private const val RETRY_DELAY_MS = 60L
    private const val TOKEN_BYTES = 16

    fun acquire(homeDir: File = DesktopHome.dir(), file: File?): SingleInstanceResult {
        runCatching { homeDir.mkdirs() }
        tryBecomePrimary(homeDir)?.let { return it }

        repeat(FORWARD_RETRIES) {
            if (tryForward(homeDir, file)) return SingleInstanceResult.Forwarded
            tryBecomePrimary(homeDir)?.let { return it }
            runCatching { Thread.sleep(RETRY_DELAY_MS) }
        }
        // Fail-open: never block the user from opening a document if IPC cannot reach a stale lock.
        return SingleInstanceResult.Primary(lock = null, channel = null, server = null, portFile = null)
    }

    private fun tryBecomePrimary(homeDir: File): SingleInstanceResult.Primary? {
        val lockFile = File(homeDir, LOCK_FILE)
        val channel = runCatching {
            FileChannel.open(lockFile.toPath(), StandardOpenOption.CREATE, StandardOpenOption.WRITE)
        }.getOrNull() ?: return null

        val lock = try {
            channel.tryLock()
        } catch (_: OverlappingFileLockException) {
            runCatching { channel.close() }
            return null
        } catch (_: Throwable) {
            runCatching { channel.close() }
            return null
        }
        if (lock == null) {
            runCatching { channel.close() }
            return null
        }

        val server = runCatching { ServerSocket(0, 16, InetAddress.getLoopbackAddress()) }.getOrNull()
            ?: run {
                runCatching { lock.release() }
                runCatching { channel.close() }
                return null
            }

        val token = generateToken()
        val portFile = File(homeDir, PORT_FILE)
        if (!writeEndpoint(portFile, server.localPort, token)) {
            runCatching { server.close() }
            runCatching { lock.release() }
            runCatching { channel.close() }
            return null
        }

        val primary = SingleInstanceResult.Primary(lock, channel, server, portFile)
        startListener(server, token, primary)
        return primary
    }

    private fun startListener(
        server: ServerSocket,
        expectedToken: String,
        primary: SingleInstanceResult.Primary,
    ) {
        val expectedBytes = expectedToken.toByteArray(StandardCharsets.UTF_8)
        val thread = Thread(
            {
                while (!server.isClosed) {
                    val client = try {
                        server.accept()
                    } catch (_: SocketException) {
                        break
                    } catch (_: Throwable) {
                        break
                    }
                    handleClient(client, expectedBytes, primary)
                }
            },
            "mobix-single-instance",
        )
        thread.isDaemon = true
        thread.start()
    }

    private fun handleClient(
        client: Socket,
        expectedToken: ByteArray,
        primary: SingleInstanceResult.Primary,
    ) {
        client.use { socket ->
            runCatching {
                socket.soTimeout = SOCKET_TIMEOUT_MS
                val reader = BufferedReader(InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))
                val writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8))
                val tokenLine = reader.readLine() ?: return@runCatching
                val tokenBytes = tokenLine.toByteArray(StandardCharsets.UTF_8)
                if (!MessageDigest.isEqual(expectedToken, tokenBytes)) return@runCatching

                val cmdLine = reader.readLine() ?: return@runCatching
                val file = parseCommand(cmdLine) ?: if (cmdLine == CMD_FOCUS) null else return@runCatching
                writer.write(ACK_OK)
                writer.newLine()
                writer.flush()
                primary.dispatch(file)
            }
        }
    }

    internal fun parseCommand(cmdLine: String): File? = when {
        cmdLine == CMD_FOCUS -> null
        cmdLine.startsWith("$CMD_OPEN\t") -> {
            val path = cmdLine.removePrefix("$CMD_OPEN\t")
            path.takeIf { it.isNotEmpty() }?.let(::File)
        }
        else -> null
    }

    private fun tryForward(homeDir: File, file: File?): Boolean {
        val portFile = File(homeDir, PORT_FILE)
        val endpoint = readEndpoint(portFile) ?: return false
        return runCatching {
            Socket().use { socket ->
                socket.soTimeout = SOCKET_TIMEOUT_MS
                socket.connect(InetSocketAddress(InetAddress.getLoopbackAddress(), endpoint.first), SOCKET_TIMEOUT_MS)
                val writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8))
                val reader = BufferedReader(InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))
                writer.write(endpoint.second)
                writer.newLine()
                if (file != null) {
                    writer.write("$CMD_OPEN\t${file.absolutePath}")
                } else {
                    writer.write(CMD_FOCUS)
                }
                writer.newLine()
                writer.flush()
                reader.readLine() == ACK_OK
            }
        }.getOrDefault(false)
    }

    private fun writeEndpoint(portFile: File, port: Int, token: String): Boolean = runCatching {
        val tmp = File(portFile.parentFile, "${portFile.name}.tmp")
        tmp.writeText("$port\n$token\n", StandardCharsets.UTF_8)
        Files.move(tmp.toPath(), portFile.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        true
    }.recoverCatching {
        val tmp = File(portFile.parentFile, "${portFile.name}.tmp")
        tmp.writeText("$port\n$token\n", StandardCharsets.UTF_8)
        Files.move(tmp.toPath(), portFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
        true
    }.getOrDefault(false)

    private fun readEndpoint(portFile: File): Pair<Int, String>? = runCatching {
        if (!portFile.isFile) return null
        val lines = portFile.readLines(StandardCharsets.UTF_8)
        if (lines.size < 2) return null
        val port = lines[0].trim().toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
        val token = lines[1].trim().takeIf { it.isNotEmpty() } ?: return null
        port to token
    }.getOrNull()

    private fun generateToken(): String {
        val bytes = ByteArray(TOKEN_BYTES)
        SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
