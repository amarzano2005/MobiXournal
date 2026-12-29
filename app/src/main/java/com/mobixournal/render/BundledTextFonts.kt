package com.mobixournal.render

import android.content.Context
import android.content.res.AssetManager
import android.graphics.Typeface
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.core.content.res.ResourcesCompat
import com.mobixournal.R
import java.util.concurrent.ConcurrentHashMap

/**
 * Bundled TrueType faces (`DejaVu Sans`, `DejaVu Sans Mono`, `Inter`, and `Liberation Sans / Serif / Mono`)
 * for on-screen text rendering on Android.
 *
 * Uses [BundledFontCatalog] so UI families like `Arial`, `Georgia`, `Times New Roman`, `Cambria`,
 * `Serif`, `Courier New`, `Segoe UI`, and `Sans` render with the exact same TTFs embedded into
 * exported PDFs instead of falling back to OEM Roboto / Noto faces.
 * Falls back to `null` when [init] has not been called (e.g. headless unit tests).
 */
internal object BundledTextFonts {

    @Volatile
    private var assets: AssetManager? = null

    @Volatile
    private var appContext: Context? = null

    private val typefaces = ConcurrentHashMap<String, Typeface>()
    private val interTypefaces = ConcurrentHashMap<Boolean, Typeface>()
    private val fontFamilies = ConcurrentHashMap<BundledFontGroup, FontFamily>()

    /** Register the application's [AssetManager] (and optional [Context] for font resources) once at startup. */
    fun init(assetManager: AssetManager, context: Context? = null) {
        assets = assetManager
        if (context != null) appContext = context.applicationContext
    }

    /** Bundled [Typeface] for [family] and [bold]/[italic], or null (`Inter`, `Helvetica`, etc. when uninitialized). */
    fun typefaceFor(family: String, bold: Boolean, italic: Boolean): Typeface? {
        val key = family.trim().lowercase()
        if (key == "inter") {
            val ctx = appContext ?: return null
            val resId = if (bold) R.font.inter_bold else R.font.inter_regular
            val base = interTypefaces[bold] ?: runCatching {
                ResourcesCompat.getFont(ctx, resId)
            }.getOrNull()?.also { interTypefaces.putIfAbsent(bold, it) } ?: return null
            return if (italic) Typeface.create(base, Typeface.ITALIC) else base
        }
        val mgr = assets ?: return null
        val group = BundledFontCatalog.groupFor(family, allowFallback = true) ?: return null
        val path = BundledFontCatalog.assetPath(group, bold, italic)
        val base = typefaces[path] ?: runCatching {
            Typeface.createFromAsset(mgr, path)
        }.getOrNull()?.also { typefaces.putIfAbsent(path, it) } ?: return null
        if (group == BundledFontGroup.DEJAVU_MONO && (bold || italic)) {
            val style = when {
                bold && italic -> Typeface.BOLD_ITALIC
                bold -> Typeface.BOLD
                else -> Typeface.ITALIC
            }
            return Typeface.create(base, style)
        }
        return base
    }

    /** Bundled single-face `STIX Two Math` typeface, or null if assets are uninitialized. */
    fun mathTypeface(): Typeface? = typefaceFor("STIX Two Math", bold = false, italic = false)

    /** Bundled Compose [FontFamily] for [family], or null (`Inter`, `Helvetica`, or uninitialized tests). */
    fun fontFamilyFor(family: String): FontFamily? {
        val mgr = assets ?: return null
        val group = BundledFontCatalog.groupFor(family, allowFallback = true) ?: return null
        return fontFamilies[group] ?: runCatching {
            if (group == BundledFontGroup.DEJAVU_MONO) {
                FontFamily(
                    Font(BundledFontCatalog.assetPath(group, bold = false, italic = false), mgr, FontWeight.Normal, FontStyle.Normal),
                )
            } else {
                FontFamily(
                    Font(BundledFontCatalog.assetPath(group, bold = false, italic = false), mgr, FontWeight.Normal, FontStyle.Normal),
                    Font(BundledFontCatalog.assetPath(group, bold = true, italic = false), mgr, FontWeight.Bold, FontStyle.Normal),
                    Font(BundledFontCatalog.assetPath(group, bold = false, italic = true), mgr, FontWeight.Normal, FontStyle.Italic),
                    Font(BundledFontCatalog.assetPath(group, bold = true, italic = true), mgr, FontWeight.Bold, FontStyle.Italic),
                )
            }
        }.getOrNull()?.also { fontFamilies.putIfAbsent(group, it) }
    }
}
