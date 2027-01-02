package com.mobixournal.ui

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import com.mobixournal.ui.theme.smoothSectionTransform
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mobixournal.design.ChromeGlyph
import com.mobixournal.design.ProjectLinks
import com.mobixournal.ui.theme.FloatingDialog
import com.mobixournal.ui.theme.chromeSlideSpringSpec
import com.mobixournal.ui.theme.predictiveBackAlpha
import com.mobixournal.ui.theme.predictiveBackScale
import com.mobixournal.ui.theme.rememberReducedMotion
import kotlin.coroutines.cancellation.CancellationException
import com.mobixournal.ui.theme.ModernTheme

/**
 * The first-launch tour in two compact steps:
 *
 * 1. **Quick setup** — handedness (toolbar edge) and default document format (`.mobix` or `.xopp`,
 *    plus PDF embedding), written straight through as tapped.
 * 2. **Support MobiXournal** — optional invitation to star the open-source repository on GitHub,
 *    followed by **Start writing**.
 *
 * Asked once: [EditorScreen] shows it until `hasSeenOnboarding` is set, and resetting the settings
 * keeps that flag ([AppSettings.factoryDefaults]).
 */
@Composable
fun OnboardingDialog(
    onDismiss: () -> Unit,
    toolbarPosition: ToolbarPosition = ToolbarPosition.LEFT,
    onToolbarPosition: (ToolbarPosition) -> Unit = {},
    documentFormat: NewDocumentFormat = NewDocumentFormat.MOBIX,
    onDocumentFormat: (NewDocumentFormat) -> Unit = {},
    embedPdf: Boolean = true,
    onEmbedPdf: (Boolean) -> Unit = {},
) {
    var step by remember { mutableIntStateOf(1) }
    val totalSteps = 2
    val uriHandler = LocalUriHandler.current
    val backProgress = remember { Animatable(0f) }
    val reducedMotion = rememberReducedMotion()

    PredictiveBackHandler(enabled = true) { progress ->
        try {
            progress.collect { backEvent ->
                if (!reducedMotion) backProgress.snapTo(backEvent.progress)
            }
            if (step > 1) {
                step--
                backProgress.animateTo(0f, chromeSlideSpringSpec())
            } else {
                onDismiss()
            }
        } catch (_: CancellationException) {
            backProgress.animateTo(0f, chromeSlideSpringSpec())
        }
    }

    FloatingDialog(
        onDismissRequest = onDismiss,
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        val p = backProgress.value
                        if (p > 0f && !reducedMotion) {
                            val s = predictiveBackScale(p)
                            scaleX = s
                            scaleY = s
                            alpha = predictiveBackAlpha(p)
                        }
                    }
                    .verticalScroll(rememberScrollState()),
            ) {
                AnimatedContent(
                    targetState = step,
                    transitionSpec = { smoothSectionTransform(animateSize = true) },
                    label = "onboardingStep",
                ) { currentStep ->
                    if (currentStep == 1) {
                        OnboardingStepQuickSetup(
                            toolbarPosition = toolbarPosition,
                            onToolbarPosition = onToolbarPosition,
                            documentFormat = documentFormat,
                            onDocumentFormat = onDocumentFormat,
                            embedPdf = embedPdf,
                            onEmbedPdf = onEmbedPdf,
                        )
                    } else {
                        OnboardingStepSupport(
                            onStarOnGitHub = { uriHandler.openUri(ProjectLinks.GITHUB) },
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (step < totalSteps) {
                TextButton(onClick = { step++ }) {
                    Text("Next")
                }
            } else {
                Button(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(ModernTheme.capsuleCornerRadiusDp),
                ) {
                    Text("Start writing")
                }
            }
        },
        dismissButton = {
            // The first step has nothing behind it, so its dismissal is the tour's own Skip.
            TextButton(onClick = { if (step > 1) step-- else onDismiss() }) {
                Text(if (step > 1) "Back" else "Skip")
            }
        },
    )
}

@Composable
private fun OnboardingStepQuickSetup(
    toolbarPosition: ToolbarPosition,
    onToolbarPosition: (ToolbarPosition) -> Unit,
    documentFormat: NewDocumentFormat,
    onDocumentFormat: (NewDocumentFormat) -> Unit,
    embedPdf: Boolean,
    onEmbedPdf: (Boolean) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(
            text = "Quick setup",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )

        OnboardingStepHandedness(toolbarPosition, onToolbarPosition)
        OnboardingStepDocumentFormat(documentFormat, onDocumentFormat, embedPdf, onEmbedPdf)

        Text(
            text = "Changeable anytime in Settings.",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun OnboardingStepSupport(onStarOnGitHub: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.Star,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp),
            )
        }

        Text(
            text = "Support MobiXournal",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )

        Text(
            text = "MobiXournal is free and open-source. Give us a star on GitHub to follow updates and support development.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )

        OutlinedButton(
            onClick = onStarOnGitHub,
            shape = RoundedCornerShape(ModernTheme.capsuleCornerRadiusDp),
            modifier = Modifier.padding(top = 4.dp),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.Star,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(4.dp))
            Text("Star on GitHub")
            Spacer(Modifier.width(12.dp))
            Icon(
                imageVector = ChromeGlyph.GITHUB.imageVector(),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
