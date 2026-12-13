package com.mobixournal.render

import android.content.res.AssetManager
import android.graphics.Typeface
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import java.util.concurrent.ConcurrentHashMap

/**
 * Bundled DejaVu Sans / DejaVu Sans Mono faces for on-screen text rendering on Android.
 *
 * Keeps `"Sans"` (Xournal++'s default Pango alias), `"DejaVu Sans"`, and `"Monospace"` visually
 * aligned with desktop MobiXournal and desktop Xournal++ instead of falling back to Roboto.
 * Falls back to `null` when [init] has not been called (e.g. headless unit tests).
 */
internal object BundledTextFonts {

    @Volatile
    private var assets: AssetManager? = null

    private val typefaces = ConcurrentHashMap<PdfBundledFace, Typeface>()

    @Volatile
    private var sansFamily: FontFamily? = null

    @Volatile
    private var monoFamily: FontFamily? = null

    /** Register the application's [AssetManager] once at startup. */
    fun init(assetManager: AssetManager) {
        assets = assetManager
    }

    /** Bundled [Typeface] for [family] (`Sans`, `DejaVu Sans`, `Monospace`) and [bold]/[italic], or null. */
    fun typefaceFor(family: String, bold: Boolean, italic: Boolean): Typeface? {
        val mgr = assets ?: return null
        val key = family.trim().lowercase()
        val face = when {
            key == "sans" || key == "sans-serif" || key == "dejavu sans" || key == "dejavusans" -> when {
                bold && italic -> PdfBundledFace.PROPORTIONAL_BOLD_ITALIC
                bold -> PdfBundledFace.PROPORTIONAL_BOLD
                italic -> PdfBundledFace.PROPORTIONAL_ITALIC
                else -> PdfBundledFace.PROPORTIONAL
            }
            key == "monospace" || key == "mono" || key == "dejavu sans mono" || key == "dejavusansmono" ->
                PdfBundledFace.MONOSPACE
            else -> return null
        }
        val base = typefaces[face] ?: runCatching {
            Typeface.createFromAsset(mgr, face.assetPath)
        }.getOrNull()?.also { typefaces.putIfAbsent(face, it) } ?: return null
        if (face == PdfBundledFace.MONOSPACE && (bold || italic)) {
            val style = when {
                bold && italic -> Typeface.BOLD_ITALIC
                bold -> Typeface.BOLD
                else -> Typeface.ITALIC
            }
            return Typeface.create(base, style)
        }
        return base
    }

    /** Bundled Compose [FontFamily] for [family] (`Sans`, `DejaVu Sans`, `Monospace`), or null. */
    fun fontFamilyFor(family: String): FontFamily? {
        val mgr = assets ?: return null
        val key = family.trim().lowercase()
        return when {
            key == "sans" || key == "sans-serif" || key == "dejavu sans" || key == "dejavusans" ->
                sansFamily ?: runCatching {
                    FontFamily(
                        Font(PdfBundledFace.PROPORTIONAL.assetPath, mgr, FontWeight.Normal, FontStyle.Normal),
                        Font(PdfBundledFace.PROPORTIONAL_BOLD.assetPath, mgr, FontWeight.Bold, FontStyle.Normal),
                        Font(PdfBundledFace.PROPORTIONAL_ITALIC.assetPath, mgr, FontWeight.Normal, FontStyle.Italic),
                        Font(PdfBundledFace.PROPORTIONAL_BOLD_ITALIC.assetPath, mgr, FontWeight.Bold, FontStyle.Italic),
                    )
                }.getOrNull()?.also { sansFamily = it }
            key == "monospace" || key == "mono" || key == "dejavu sans mono" || key == "dejavusansmono" ->
                monoFamily ?: runCatching {
                    FontFamily(
                        Font(PdfBundledFace.MONOSPACE.assetPath, mgr, FontWeight.Normal, FontStyle.Normal),
                    )
                }.getOrNull()?.also { monoFamily = it }
            else -> null
        }
    }
}
