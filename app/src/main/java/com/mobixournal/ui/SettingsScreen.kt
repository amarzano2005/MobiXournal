package com.mobixournal.ui

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import com.mobixournal.design.ChromeGlyph
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mobixournal.design.SettingsGlyph
import com.mobixournal.ui.theme.ModernTheme
import com.mobixournal.ui.theme.chromeIsDark
import com.mobixournal.ui.theme.chromeSlideSpringSpec
import com.mobixournal.ui.theme.predictiveBackTransform
import com.mobixournal.ui.theme.rememberReducedMotion
import kotlin.coroutines.cancellation.CancellationException

/** Macro-area grouping for settings tests and legacy area lookups. */
enum class SettingsArea(
    val title: String,
    val summary: String,
    val sections: List<SettingsSection>,
    val icon: ImageVector,
) {
    INPUT(
        "Input",
        "Stylus pressure, pen side buttons, hover, finger gestures, and keyboard shortcuts.",
        listOf(SettingsSection.STYLUS, SettingsSection.GESTURES, SettingsSection.SHORTCUTS),
        SettingsGlyph.STYLUS.imageVector(),
    ),
    DRAWING(
        "Drawing",
        "Default tool, snapping, figure sizes and shapes, and the pen palette.",
        listOf(SettingsSection.EDITOR, SettingsSection.FIGURES, SettingsSection.COLORS, SettingsSection.RING),
        SettingsGlyph.FIGURES.imageVector(),
    ),
    INTERFACE(
        "Interface",
        "Toolbar layout, momentum and panning, theme.",
        listOf(SettingsSection.TOOLBAR, SettingsSection.NAVIGATION, SettingsSection.FOCUS_MODE, SettingsSection.APPEARANCE),
        SettingsGlyph.APPEARANCE.imageVector(),
    ),
    APP(
        "App & data",
        "The format of new documents, storage limits, and settings backup.",
        listOf(SettingsSection.DOCUMENTS, SettingsSection.STORAGE, SettingsSection.BACKUP),
        SettingsGlyph.STORAGE.imageVector(),
    ),
    ABOUT(
        "About",
        "The build in hand, its update check, the credits it owes, and the doors to the project.",
        listOf(SettingsSection.ABOUT),
        SettingsGlyph.ABOUT.imageVector(),
    ),
}

/** Searchable settings sections mapped onto the eight [SettingsDestination] pages. */
enum class SettingsSection(
    val title: String,
    val summary: String,
    val keywords: String,
    /** The glyph the section's row carries, so a list of sections is read at a glance. */
    val icon: ImageVector,
    /**
     * The section's controls are drawn **on its area's page**, in place of the row that would open them: a
     * page holding one answer and one switch is a level of indirection the reader pays for twice, and they
     * still reach it by search — this flag only decides how the area list draws the entry (`SectionRows`).
     */
    val inline: Boolean = false,
) {
    STYLUS(
        "Stylus",
        "Finger drawing, hover preview, pen side button, pressure feel.",
        "pressure multiplier minimum floor pen side button barrel button double tap double-click while held " +
            "hover preview palm rejection finger drawing touch eraser whole stroke partial tip stylus pen presets " +
            "diagnostics thickness stroke precision sampling",
        SettingsGlyph.STYLUS.imageVector(),
    ),
    EDITOR(
        "Editor",
        "Default tool, page paper, and snapping to grid or 15° rotations.",
        "default tool startup snapping snap grid ruling rotation angle degrees layer pages " +
            "paper a4 a5 letter legal portrait landscape tint dotted graph ruled page size",
        SettingsGlyph.EDITOR.imageVector(),
    ),
    TOOLBAR(
        "Toolbars",
        "Main Toolbar position and buttons, and Secondary Toolbar (figures) configuration.",
        "main toolbar position left right handed left-handed right-handed buttons order hide show " +
            "reorder rail secondary top bar figures",
        SettingsGlyph.TOOLBAR.imageVector(),
    ),
    FIGURES(
        "Figures",
        "Shape recognition, default figure stroke, tables, and variant defaults.",
        "shape recognition recognize recognizer recogniser sensitivity calibration proportion aspect lock " +
            "header row columns figure size width shapes submenu triangle trapezoid scalene angles rectangle " +
            "ellipse polygon sides arrow table circuit logic guides",
        SettingsGlyph.FIGURES.imageVector(),
    ),
    COLORS(
        "Colors",
        "Add, edit or remove the swatches every color picker offers.",
        "colour color palette swatch favourite favorite custom hex pen highlighter add remove " +
            "restore default theme",
        SettingsGlyph.COLORS.imageVector(),
    ),
    RING(
        "Ring",
        "Arrange Ring faces at the pen tip.",
        "ring radial hud pen tip pen side button barrel button swatches colours color widths tools slot face position " +
            "favourite flick automatic reset",
        SettingsGlyph.RING.imageVector(),
    ),
    GESTURES(
        "Finger gestures",
        "What canvas double-tap, two-finger tap, and three-finger tap do.",
        "finger gestures touch two finger tap double tap double-click three triple tap undo redo toggle eraser " +
            "select marquee lasso full page focus mode hand multitouch multi-touch tap",
        SettingsGlyph.GESTURES.imageVector(),
    ),
    SHORTCUTS(
        "Shortcuts",
        "One key each to jump straight to a tool or a pen color.",
        "keyboard shortcuts hardware expresskey tablet remote button detect assignment focus mode",
        SettingsGlyph.SHORTCUTS.imageVector(),
    ),
    NAVIGATION(
        "Navigation",
        "Momentum scrolling, deceleration, and panning sensitivity.",
        "momentum scroll scrolling glide inertia deceleration pan panning sensitivity speed zoom full page scrollbar",
        SettingsGlyph.NAVIGATION.imageVector(),
    ),
    FOCUS_MODE(
        "Focus mode",
        "Customize the Focus mode floating bar and its tools.",
        "focus mode floating bar full page tools dock vertical horizontal",
        SettingsGlyph.FOCUS_MODE.imageVector(),
    ),
    APPEARANCE(
        "Appearance",
        "The app's theme: light, dark or the system setting.",
        "appearance interface theme dark light system mode keep screen on awake display navigation bar",
        SettingsGlyph.APPEARANCE.imageVector(),
        inline = true,
    ),
    DOCUMENTS(
        "Documents",
        "The format a new document is written in, auto-save, and embedded PDFs.",
        "document format default format default new document mobix xopp xournal++ desktop " +
            "interchange file type extension save as autosave auto save embed pdf living graph table flattened portable",
        SettingsGlyph.DOCUMENTS.imageVector(),
    ),
    STORAGE(
        "Storage",
        "Standalone audio recordings, text import limit, and PDF cache budget.",
        "storage limit size text import markdown plain text megabytes cache pdf prune disk space " +
            "audio recording m4a standalone",
        SettingsGlyph.STORAGE.imageVector(),
    ),
    BACKUP(
        "Backup",
        "Export or import settings to and from a JSON file, or reset defaults.",
        "backup export import json file restore reset settings transfer migrate",
        SettingsGlyph.BACKUP.imageVector(),
    ),
    ABOUT(
        "About",
        "Version, update check, privacy policy, credits, license, and feedback.",
        "about version build number licence license gpl privacy policy credits xournal nexopp copy details " +
            "update latest feedback report bug problem issue crash suggest idea feature request github tracker help support contact",
        SettingsGlyph.ABOUT.imageVector(),
        inline = true,
    ),
}

private fun SettingsSection.scrollGroupTitle(): String = when (this) {
    SettingsSection.STYLUS -> "Pressure"
    SettingsSection.GESTURES -> "Touch & gestures"
    SettingsSection.EDITOR -> "Page"
    SettingsSection.FIGURES -> "Figures"
    SettingsSection.NAVIGATION -> "Navigation & momentum"
    SettingsSection.COLORS -> "Favorite colors"
    SettingsSection.RING -> "Ring"
    SettingsSection.APPEARANCE -> "Theme"
    SettingsSection.TOOLBAR -> "Toolbars"
    SettingsSection.FOCUS_MODE -> "Floating bar"
    SettingsSection.SHORTCUTS -> "Tool toggles"
    SettingsSection.DOCUMENTS -> "New documents"
    SettingsSection.STORAGE -> "Storage"
    SettingsSection.BACKUP -> "Backup & reset"
    SettingsSection.ABOUT -> "About"
}

/**
 * Settings screen: on wide screens ([SETTINGS_TWO_PANE_MIN_WIDTH] and above) a permanent sidebar
 * lists the eight dynamic [SettingsDestination]s grouped under their [SettingsGroupCategory]
 * eyebrows beside the active destination; on narrower screens a flat 1-tap grouped index opens any
 * destination directly. Both shapes share live keyword search via [settingsSearchResults].
 */
@Composable
fun SettingsScreen(
    settings: AppSettings,
    onChange: (AppSettings) -> Unit,
    onBack: () -> Unit,
    penDiagnostics: Boolean = false,
    onPenDiagnostics: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var selectedDestination by remember { mutableStateOf<SettingsDestination?>(null) }
    var query by remember { mutableStateOf("") }
    val results = remember(query) { settingsSearchResults(query) }
    val backProgress = remember { Animatable(0f) }
    var backEdge by remember { mutableIntStateOf(0) }
    val reducedMotion = rememberReducedMotion()
    val density = LocalDensity.current

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .predictiveBackTransform({ backProgress.value }, { backEdge }, reducedMotion, density.density),
    ) {
        val twoPane = maxWidth >= SETTINGS_TWO_PANE_MIN_WIDTH
        val willCloseRoot = query.isEmpty() && (twoPane || selectedDestination == null)

        PredictiveBackHandler(enabled = true) { progress ->
            try {
                progress.collect { e -> backEdge = e.swipeEdge; if (willCloseRoot && !reducedMotion) backProgress.snapTo(e.progress) }
                when {
                    !twoPane && selectedDestination != null -> selectedDestination = null
                    query.isNotEmpty() -> query = ""
                    else -> onBack()
                }
            } catch (_: CancellationException) {
                backProgress.animateTo(0f, chromeSlideSpringSpec())
            }
        }

        if (twoPane) {
            TwoPaneSettings(
                query = query,
                onQuery = { query = it },
                results = results,
                selected = selectedDestination,
                onSelect = { selectedDestination = it },
                settings = settings,
                onChange = onChange,
                onBack = onBack,
                penDiagnostics = penDiagnostics,
                onPenDiagnostics = onPenDiagnostics,
            )
        } else {
            StackedSettings(
                query = query,
                onQuery = { query = it },
                results = results,
                destination = selectedDestination,
                onDestination = { selectedDestination = it },
                settings = settings,
                onChange = onChange,
                onBack = onBack,
                penDiagnostics = penDiagnostics,
                onPenDiagnostics = onPenDiagnostics,
            )
        }
    }
}

/** Wide master/detail layout: grouped searchable sidebar on the left, active destination on the right. */
@Composable
private fun TwoPaneSettings(
    query: String,
    onQuery: (String) -> Unit,
    results: List<SettingsSection>,
    selected: SettingsDestination?,
    onSelect: (SettingsDestination) -> Unit,
    settings: AppSettings,
    onChange: (AppSettings) -> Unit,
    onBack: () -> Unit,
    penDiagnostics: Boolean,
    onPenDiagnostics: (Boolean) -> Unit,
) {
    val visibleDestinations = remember(query, results) {
        if (query.isBlank()) SettingsDestination.entries
        else results.map { it.toDestination() }.distinct()
    }
    val activeDestination = when {
        query.isBlank() -> selected ?: SettingsDestination.PEN_INPUT
        selected in visibleDestinations -> selected
        else -> visibleDestinations.firstOrNull()
    }

    SettingsChrome(
        title = "Settings",
        onBack = { if (query.isNotEmpty()) onQuery("") else onBack() },
    ) { padding ->
        Row(Modifier.fillMaxSize().padding(padding)) {
            SettingsSidebar(
                query = query,
                onQuery = onQuery,
                selected = activeDestination,
                visibleDestinations = visibleDestinations,
                onSelect = onSelect,
                modifier = Modifier
                    .width(248.dp)
                    .fillMaxHeight()
                    .background(MaterialTheme.colorScheme.surfaceContainerLow),
            )
            Box(
                Modifier
                    .fillMaxHeight()
                    .width(1.dp)
                    .background(ModernTheme.hairlineBorder(chromeIsDark())),
            )
            TwoPaneDetailPane(
                activeDestination = activeDestination,
                query = query,
                settings = settings,
                onChange = onChange,
                penDiagnostics = penDiagnostics,
                onPenDiagnostics = onPenDiagnostics,
                onNavigate = onSelect,
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
        }
    }
}

@Composable
private fun TwoPaneDetailPane(
    activeDestination: SettingsDestination?,
    query: String,
    settings: AppSettings,
    onChange: (AppSettings) -> Unit,
    penDiagnostics: Boolean,
    onPenDiagnostics: (Boolean) -> Unit,
    onNavigate: (SettingsDestination) -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewport = rememberSettingsScrollViewport()
    Column(
        modifier = modifier
            .settingsViewport(viewport)
            .imePadding()
            .verticalScroll(viewport.state)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.Start,
    ) {
        Column(Modifier.widthIn(max = 840.dp).fillMaxWidth()) {
            CompositionLocalProvider(LocalSettingsScrollViewport provides viewport) {
                if (activeDestination == null) {
                    Box(
                        Modifier.fillMaxWidth().padding(vertical = 32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "No setting matches “$query”.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    SettingsTransitionHost(
                        target = activeDestination,
                        onSwap = { viewport.state.scrollTo(0) },
                    ) { dest ->
                        Column(Modifier.fillMaxWidth()) {
                            TabletSectionHeader(dest)
                            DestinationBody(dest, settings, onChange, penDiagnostics, onPenDiagnostics, onNavigate)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TabletSectionHeader(destination: SettingsDestination) {
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 20.dp)) {
        Text(
            text = destination.category.title.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = destination.title,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = destination.subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Narrow single-pane layout: 1-tap grouped index (with live search) and dynamic destination pages. */
@Composable
private fun StackedSettings(
    query: String,
    onQuery: (String) -> Unit,
    results: List<SettingsSection>,
    destination: SettingsDestination?,
    onDestination: (SettingsDestination?) -> Unit,
    settings: AppSettings,
    onChange: (AppSettings) -> Unit,
    onBack: () -> Unit,
    penDiagnostics: Boolean,
    onPenDiagnostics: (Boolean) -> Unit,
) {
    SettingsChrome(
        title = destination?.title ?: "Settings",
        onBack = {
            when {
                destination != null -> onDestination(null)
                query.isNotEmpty() -> onQuery("")
                else -> onBack()
            }
        },
    ) { padding ->
        var scrollTarget by remember { mutableStateOf<String?>(null) }
        val indexScroll = rememberScrollState()
        val detailViewport = rememberSettingsScrollViewport()
        SettingsTransitionHost(
            target = destination,
            onSwap = { if (destination != null && scrollTarget == null) detailViewport.state.scrollTo(0) },
        ) { openDest ->
            if (openDest != null) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .imePadding()
                        .padding(vertical = 8.dp)
                        .settingsViewport(detailViewport)
                        .verticalScroll(detailViewport.state),
                ) {
                    CompositionLocalProvider(
                        LocalSettingsScrollViewport provides detailViewport,
                        LocalSettingsScrollTarget provides scrollTarget,
                    ) {
                        DestinationBody(openDest, settings, onChange, penDiagnostics, onPenDiagnostics) {
                            scrollTarget = null
                            onDestination(it)
                        }
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .imePadding()
                        .padding(vertical = 8.dp)
                        .verticalScroll(indexScroll),
                ) {
                    SettingsSearchField(
                        query = query,
                        onQuery = onQuery,
                        modifier = Modifier.padding(bottom = 16.dp),
                    )
                    if (query.isNotEmpty()) {
                        SearchResultRows(query, results) { dest, section ->
                            scrollTarget = section.scrollGroupTitle()
                            onDestination(dest)
                        }
                    } else {
                        GroupedSettingsIndex(settings = settings, onOpenDestination = {
                            scrollTarget = null
                            onDestination(it)
                        })
                    }
                }
            }
        }
    }
}

@Composable
private fun DestinationBody(
    destination: SettingsDestination,
    settings: AppSettings,
    onChange: (AppSettings) -> Unit,
    penDiagnostics: Boolean,
    onPenDiagnostics: (Boolean) -> Unit,
    onNavigate: (SettingsDestination) -> Unit = {},
) {
    when (destination) {
        SettingsDestination.PEN_INPUT -> PenInputSection(
            settings = settings,
            onChange = onChange,
            penDiagnostics = penDiagnostics,
            onPenDiagnostics = onPenDiagnostics,
            onOpenFocusMode = { onNavigate(SettingsDestination.FOCUS_MODE) },
        )
        SettingsDestination.CANVAS_TOOLS -> CanvasToolsSection(settings, onChange)
        SettingsDestination.PALETTE_RING -> PaletteRingSection(settings, onChange)
        SettingsDestination.WORKSPACE -> WorkspaceSection(settings, onChange)
        SettingsDestination.FOCUS_MODE -> FocusModeSection(settings, onChange)
        SettingsDestination.SHORTCUTS -> ShortcutsSection(settings, onChange)
        SettingsDestination.FILES_DATA -> FilesDataSection(settings, onChange)
        SettingsDestination.ABOUT -> AboutSection()
    }
}

/** Shared scaffold for Settings screens on the theme background so panel cards elevate cleanly. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsChrome(title: String, onBack: () -> Unit, body: @Composable (PaddingValues) -> Unit) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                    },
                    navigationIcon = {
                        Box(
                            modifier = Modifier
                                .padding(start = 4.dp)
                                .size(48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onBack),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = ChromeGlyph.CHEVRON_RIGHT.imageVector(),
                                contentDescription = "Back",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(20.dp).rotate(180f),
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                        titleContentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                )
                SettingsDivider()
            }
        },
    ) { padding -> body(padding) }
}

/** Leading accent icon badge shared by About doors and inline choice triggers. */
@Composable
internal fun SectionGlyph(icon: ImageVector) {
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp),
        )
    }
    Spacer(Modifier.width(12.dp))
}

@Composable
private fun IndexSectionGlyph(icon: ImageVector) {
    Icon(
        icon,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(20.dp),
    )
    Spacer(Modifier.width(14.dp))
}

/**
 * Tappable row inside a [SettingsCard]: optional compact glyph badge, title, optional summary,
 * optional live trailing readout, and a subtle disclosure chevron.
 */
@Composable
internal fun SectionRow(
    title: String,
    summary: String? = null,
    icon: ImageVector? = null,
    valueLabel: String? = null,
    onClick: () -> Unit,
) {
    val reach = LocalSettingsCardInset.current
    Row(
        modifier = Modifier
            .fullBleedRow(reach)
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = reach, vertical = settingsCellInset(reach)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) IndexSectionGlyph(icon)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (summary.isNullOrBlank()) FontWeight.Medium else FontWeight.Normal,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!summary.isNullOrBlank()) {
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (!valueLabel.isNullOrBlank()) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = valueLabel,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 120.dp),
            )
        }
        Spacer(Modifier.width(6.dp))
        Icon(
            ChromeGlyph.CHEVRON_RIGHT.imageVector(),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
            modifier = Modifier.size(18.dp),
        )
    }
}
