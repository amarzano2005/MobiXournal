package com.mobixournal.desktop.tools

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font as PlatformFont
import com.mobixournal.render.BundledFontCatalog
import com.mobixournal.render.BundledFontGroup
import java.io.File

/**
 * Discovers system TrueType/OpenType font files on Desktop and exposes matching bundled Liberation
 * Compose [FontFamily] fallbacks so Compose text rendering and
 * [com.mobixournal.desktop.io.DesktopPdfFonts] embed the same faces.
 */
internal object DesktopFontFiles {

    val liberationSans: FontFamily by lazy { bundledFamily(BundledFontGroup.LIBERATION_SANS) }
    val liberationSerif: FontFamily by lazy { bundledFamily(BundledFontGroup.LIBERATION_SERIF) }
    val liberationMono: FontFamily by lazy { bundledFamily(BundledFontGroup.LIBERATION_MONO) }
    val stixTwoMath: FontFamily by lazy {
        FontFamily(
            PlatformFont(
                BundledFontCatalog.assetPath(BundledFontGroup.STIX_TWO_MATH, bold = false, italic = false),
                FontWeight.Normal,
                FontStyle.Normal,
            ),
        )
    }

    fun bundledFallbackFamily(family: String): FontFamily = when (BundledFontCatalog.groupFor(family, allowFallback = true)) {
        BundledFontGroup.LIBERATION_SERIF -> liberationSerif
        BundledFontGroup.LIBERATION_MONO -> liberationMono
        else -> liberationSans
    }

    private fun bundledFamily(group: BundledFontGroup): FontFamily = FontFamily(
        PlatformFont(BundledFontCatalog.assetPath(group, bold = false, italic = false), FontWeight.Normal, FontStyle.Normal),
        PlatformFont(BundledFontCatalog.assetPath(group, bold = true, italic = false), FontWeight.Bold, FontStyle.Normal),
        PlatformFont(BundledFontCatalog.assetPath(group, bold = false, italic = true), FontWeight.Normal, FontStyle.Italic),
        PlatformFont(BundledFontCatalog.assetPath(group, bold = true, italic = true), FontWeight.Bold, FontStyle.Italic),
    )

    val installedByFamily: Map<String, List<File>> by lazy {
        val dirs = buildList {
            val winDir = System.getenv("WINDIR") ?: "C:\\Windows"
            add(File(winDir, "Fonts"))
            System.getenv("LOCALAPPDATA")?.let { add(File(it, "Microsoft\\Windows\\Fonts")) }
        }
        val map = HashMap<String, MutableList<File>>()
        for (dir in dirs) {
            if (!dir.isDirectory) continue
            val files = dir.listFiles { f ->
                f.isFile && (f.extension.equals("ttf", true) || f.extension.equals("otf", true))
            } ?: continue
            for (file in files) {
                val fam = runCatching {
                    java.awt.Font.createFont(java.awt.Font.TRUETYPE_FONT, file).family
                }.getOrNull()?.trim()?.lowercase() ?: continue
                if (fam.isNotEmpty()) map.getOrPut(fam) { ArrayList(4) }.add(file)
            }
        }
        map
    }

    fun systemFontFile(filename: String): File? {
        val winDir = System.getenv("WINDIR") ?: "C:\\Windows"
        return File(File(winDir, "Fonts"), filename).takeIf { it.isFile }
    }

    fun resolveSystemFontFile(
        family: String,
        bold: Boolean,
        italic: Boolean,
        ttfOnly: Boolean = true,
    ): File? {
        val key = family.trim().lowercase()
        val named = when (key) {
            "arial" -> pickVariant("arial.ttf", "arialbd.ttf", "ariali.ttf", "arialbi.ttf", bold, italic, ttfOnly)
            "georgia" -> pickVariant("georgia.ttf", "georgiab.ttf", "georgiai.ttf", "georgiaz.ttf", bold, italic, ttfOnly)
            "times new roman", "times", "serif" -> pickVariant(
                "times.ttf", "timesbd.ttf", "timesi.ttf", "timesbi.ttf", bold, italic, ttfOnly,
            )
            "cambria" -> pickVariant("cambria.ttc", "cambriab.ttf", "cambriai.ttf", "cambriaz.ttf", bold, italic, ttfOnly)
            "segoe ui" -> pickVariant("segoeui.ttf", "segoeuib.ttf", "segoeuii.ttf", "segoeuiz.ttf", bold, italic, ttfOnly)
            "jetbrains mono" -> pickVariant("JetBrainsMono-Regular.ttf", "JetBrainsMono-Bold.ttf", null, null, bold, italic, ttfOnly)
                ?: pickVariant("consola.ttf", "consolab.ttf", "consolai.ttf", "consolaz.ttf", bold, italic, ttfOnly)
            "courier new", "courier" -> pickVariant("cour.ttf", "courbd.ttf", "couri.ttf", "courbi.ttf", bold, italic, ttfOnly)
            else -> null
        }
        if (named != null) return named

        val files = installedByFamily[key]?.filter { !ttfOnly || it.extension.equals("ttf", true) }.orEmpty()
        if (files.isEmpty()) return null
        return files.firstOrNull { file ->
            val name = file.nameWithoutExtension.lowercase()
            val fBold = name.endsWith("bd") || name.endsWith("b") || "bold" in name
            val fItalic = name.endsWith("i") || name.endsWith("bi") || "italic" in name || "oblique" in name
            fBold == bold && fItalic == italic
        } ?: files.firstOrNull { file ->
            val name = file.nameWithoutExtension.lowercase()
            !name.endsWith("bd") && !name.endsWith("b") && "bold" !in name &&
                !name.endsWith("i") && !name.endsWith("bi") && "italic" !in name && "oblique" !in name
        } ?: files.firstOrNull()
    }

    private fun pickVariant(
        regular: String,
        boldName: String?,
        italicName: String?,
        boldItalicName: String?,
        bold: Boolean,
        italic: Boolean,
        ttfOnly: Boolean,
    ): File? {
        val candidates = when {
            bold && italic -> listOfNotNull(boldItalicName, boldName, italicName, regular)
            bold -> listOfNotNull(boldName, regular)
            italic -> listOfNotNull(italicName, regular)
            else -> listOf(regular)
        }
        return candidates
            .mapNotNull(::systemFontFile)
            .firstOrNull { !ttfOnly || it.extension.equals("ttf", true) }
    }
}
