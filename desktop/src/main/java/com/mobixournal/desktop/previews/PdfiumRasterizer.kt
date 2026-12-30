package com.mobixournal.desktop.previews

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import java.io.Closeable
import java.io.File
import java.io.FileInputStream
import kotlin.math.roundToInt
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Image as SkiaImage
import org.jetbrains.skia.ImageInfo

/**
 * Thread-safe native PDFium rasteriser backed by the packaged `pdfium.dll`.
 *
 * Every native call runs under [lock] because PDFium is not safe for concurrent multi-thread access.
 * Converting the copied BGRA pixel array to a Skia [ImageBitmap] runs outside [lock] so callers do not
 * hold the native mutex while Skia allocates or uploads textures.
 */
internal object PdfiumRasterizer {

    internal val lock = Any()

    private const val MAX_DOC_BYTES = 128L * 1024L * 1024L
    private const val MAX_BITMAP_BYTES = 64L * 1024L * 1024L
    private const val FILE_CHUNK_BYTES = 64 * 1024
    private const val WHITE_ARGB = 0xFFFFFFFF.toInt()
    private const val PDFIUM_DIR_PROPERTY = "mobixournal.pdfium.dir"
    private const val COMPOSE_RESOURCES_PROPERTY = "compose.application.resources.dir"
    private const val JPACKAGE_APP_PATH_PROPERTY = "jpackage.app-path"
    private const val DLL_NAME = "pdfium.dll"

    private var initialised = false
    private var library: PdfiumLibrary? = null

    /** True when `pdfium.dll` was located and initialised cleanly on this host. */
    val isAvailable: Boolean
        get() = ensureLibrary() != null

    /** Open an in-memory PDF document; returns null if PDFium is unavailable or cannot parse [bytes]. */
    fun open(bytes: ByteArray): PdfiumDocument? {
        if (bytes.isEmpty() || bytes.size.toLong() > MAX_DOC_BYTES) return null
        val lib = ensureLibrary() ?: return null
        val mem = try {
            Memory(bytes.size.toLong()).apply { write(0L, bytes, 0, bytes.size) }
        } catch (_: Throwable) {
            return null
        }
        return loadFromMemory(lib, mem, bytes.size)
    }

    /** Stream [file] directly into native memory and open it with PDFium; returns null on failure. */
    fun open(file: File): PdfiumDocument? {
        if (!file.isFile) return null
        val length = file.length()
        if (length <= 0L || length > MAX_DOC_BYTES) return null
        val lib = ensureLibrary() ?: return null
        val mem = try {
            readFileIntoMemory(file, length)
        } catch (_: Throwable) {
            return null
        } ?: return null
        return loadFromMemory(lib, mem, length.toInt())
    }

    private fun readFileIntoMemory(file: File, length: Long): Memory? {
        val mem = Memory(length)
        val chunk = ByteArray(FILE_CHUNK_BYTES)
        var offset = 0L
        FileInputStream(file).use { input ->
            while (offset < length) {
                val maxRead = minOf(chunk.size.toLong(), length - offset).toInt()
                val read = input.read(chunk, 0, maxRead)
                if (read < 0) return null
                mem.write(offset, chunk, 0, read)
                offset += read
            }
        }
        return mem
    }

    private fun loadFromMemory(lib: PdfiumLibrary, mem: Memory, size: Int): PdfiumDocument? {
        return synchronized(lock) {
            val handle = runCatching { lib.FPDF_LoadMemDocument(mem, size, null) }.getOrNull() ?: return null
            val pageCount = runCatching { lib.FPDF_GetPageCount(handle) }.getOrDefault(0)
            PdfiumDocument(lib, handle, mem, pageCount)
        }
    }

    private fun ensureLibrary(): PdfiumLibrary? {
        synchronized(lock) {
            if (initialised) return library
            initialised = true
            val dll = locateDll() ?: return null
            library = runCatching {
                val loaded = Native.load(dll.absolutePath, PdfiumLibrary::class.java)
                loaded.FPDF_InitLibrary()
                loaded
            }.getOrNull()
            return library
        }
    }

    /** Locate the packaged `pdfium.dll` strictly from known app properties, never Windows `PATH`. */
    private fun locateDll(): File? {
        System.getProperty(PDFIUM_DIR_PROPERTY)?.takeIf { it.isNotBlank() }?.let { dir ->
            if (dir == "disabled") return null
            return File(dir, DLL_NAME).takeIf { it.isFile }
        }
        System.getProperty(COMPOSE_RESOURCES_PROPERTY)?.takeIf { it.isNotBlank() }?.let { dir ->
            File(dir, DLL_NAME).takeIf { it.isFile }?.let { return it }
        }
        System.getProperty(JPACKAGE_APP_PATH_PROPERTY)?.takeIf { it.isNotBlank() }?.let { appPath ->
            val parent = File(appPath).absoluteFile.parentFile ?: return@let
            File(parent, "app/resources/$DLL_NAME").takeIf { it.isFile }?.let { return it }
        }
        return null
    }

    internal class RasterPixels(val width: Int, val height: Int, val stride: Int, val bytes: ByteArray)

    internal fun renderRegionLocked(
        lib: PdfiumLibrary,
        page: Pointer,
        width: Int,
        height: Int,
        startX: Int,
        startY: Int,
        sizeX: Int,
        sizeY: Int,
    ): RasterPixels? {
        if (width <= 0 || height <= 0 || width.toLong() * height.toLong() * 4L > MAX_BITMAP_BYTES) return null
        val bmp = lib.FPDFBitmap_Create(width, height, 1) ?: return null
        return try {
            lib.FPDFBitmap_FillRect(bmp, 0, 0, width, height, WHITE_ARGB)
            lib.FPDF_RenderPageBitmap(bmp, page, startX, startY, sizeX, sizeY, 0, PdfiumLibrary.FPDF_ANNOT)
            val stride = lib.FPDFBitmap_GetStride(bmp)
            val buffer = lib.FPDFBitmap_GetBuffer(bmp) ?: return null
            if (stride <= 0) return null
            val total = stride.toLong() * height.toLong()
            if (total <= 0L || total > Int.MAX_VALUE) return null
            RasterPixels(width, height, stride, buffer.getByteArray(0L, total.toInt()))
        } finally {
            lib.FPDFBitmap_Destroy(bmp)
        }
    }

    internal fun toImageBitmap(pixels: RasterPixels): ImageBitmap {
        val info = ImageInfo(pixels.width, pixels.height, ColorType.BGRA_8888, ColorAlphaType.PREMUL)
        return SkiaImage.makeRaster(info, pixels.bytes, pixels.stride).toComposeImageBitmap()
    }
}

/**
 * An open PDFium document holding a strong reference to its native input [buffer] until [close] completes.
 */
internal class PdfiumDocument(
    private val lib: PdfiumLibrary,
    private var handle: Pointer?,
    private var buffer: Memory?,
    val pageCount: Int,
) : Closeable {

    private var closed = false

    /** Page size in PDF points (rotation already applied by PDFium), or null if unavailable or closed. */
    fun pageSizePt(pageIndex: Int): Pair<Double, Double>? {
        return synchronized(PdfiumRasterizer.lock) {
            val doc = handle ?: return null
            if (closed || pageCount <= 0) return null
            val index = pageIndex.coerceIn(0, pageCount - 1)
            val page = lib.FPDF_LoadPage(doc, index) ?: return null
            try {
                val w = lib.FPDF_GetPageWidth(page)
                val h = lib.FPDF_GetPageHeight(page)
                if (w <= 0.0 || h <= 0.0) null else Pair(w, h)
            } finally {
                lib.FPDF_ClosePage(page)
            }
        }
    }

    /** Rasterise the entire page at [scale] px/pt onto an opaque white background. */
    fun renderPage(pageIndex: Int, scale: Float): ImageBitmap? {
        if (scale <= 0f) return null
        val pixels = synchronized(PdfiumRasterizer.lock) {
            val doc = handle ?: return null
            if (closed || pageCount <= 0) return null
            val index = pageIndex.coerceIn(0, pageCount - 1)
            val page = lib.FPDF_LoadPage(doc, index) ?: return null
            try {
                val w = (lib.FPDF_GetPageWidth(page) * scale).roundToInt().coerceAtLeast(1)
                val h = (lib.FPDF_GetPageHeight(page) * scale).roundToInt().coerceAtLeast(1)
                PdfiumRasterizer.renderRegionLocked(lib, page, w, h, 0, 0, w, h)
            } finally {
                lib.FPDF_ClosePage(page)
            }
        } ?: return null
        return PdfiumRasterizer.toImageBitmap(pixels)
    }

    /**
     * Rasterise a `(w, h)` tile at pixel origin `(x, y)` of a page scaled to `(fullW, fullH)`.
     * PDFium clips to the bitmap bounds when `startX = -x, startY = -y` and `sizeX/Y = fullW/H`.
     */
    fun renderTile(pageIndex: Int, x: Int, y: Int, w: Int, h: Int, fullW: Int, fullH: Int): ImageBitmap? {
        val pixels = synchronized(PdfiumRasterizer.lock) {
            val doc = handle ?: return null
            if (closed || pageCount <= 0) return null
            val index = pageIndex.coerceIn(0, pageCount - 1)
            val page = lib.FPDF_LoadPage(doc, index) ?: return null
            try {
                PdfiumRasterizer.renderRegionLocked(lib, page, w, h, -x, -y, fullW, fullH)
            } finally {
                lib.FPDF_ClosePage(page)
            }
        } ?: return null
        return PdfiumRasterizer.toImageBitmap(pixels)
    }

    /** Close the native handle first, then drop the strong reference to [buffer]. */
    override fun close() {
        synchronized(PdfiumRasterizer.lock) {
            if (closed) return
            closed = true
            handle?.let { runCatching { lib.FPDF_CloseDocument(it) } }
            handle = null
            buffer = null
        }
    }
}
