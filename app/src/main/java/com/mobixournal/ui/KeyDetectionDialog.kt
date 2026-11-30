package com.mobixournal.ui

import android.view.KeyEvent
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.mobixournal.design.DesignTokens
import com.mobixournal.ui.theme.FloatingSurface
import com.mobixournal.ui.theme.LocalFloatingSurfaceClosing
import com.mobixournal.ui.theme.liquidGlassSpringAnimation

private val KeyCaptureMaxWidth = 320.dp

/** Capture a keyboard key or tablet ExpressKey inside the shared floating surface. */
@Composable
internal fun KeyDetectionDialog(
    label: String,
    onKeyDetected: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var finished by remember { mutableStateOf(false) }
    val closing = LocalFloatingSurfaceClosing.current
    val dismiss = {
        if (!finished && !closing) {
            finished = true
            onDismiss()
        }
    }

    Dialog(
        onDismissRequest = dismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        val focusRequester = rememberKeyCaptureFocus()
        FloatingSurface(
            modifier = Modifier
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .widthIn(max = KeyCaptureMaxWidth)
                .fillMaxWidth()
                .liquidGlassSpringAnimation(
                    origin = TransformOrigin(0.5f, 0.5f),
                    role = DesignTokens.GlassMotion.SurfaceRole.DIALOG,
                ),
        ) {
            Column(
                modifier = Modifier
                    .focusRequester(focusRequester)
                    .onPreviewKeyEvent { event ->
                        val key = event.nativeKeyEvent
                        if (finished || closing) return@onPreviewKeyEvent true
                        if (key.action != KeyEvent.ACTION_DOWN || key.repeatCount != 0) return@onPreviewKeyEvent false
                        if (key.keyCode == KeyEvent.KEYCODE_BACK || key.keyCode == KeyEvent.KEYCODE_ESCAPE) {
                            dismiss()
                            return@onPreviewKeyEvent true
                        }
                        val detected = keyStringFromKeyEvent(key) ?: return@onPreviewKeyEvent false
                        finished = true
                        onKeyDetected(detected)
                        true
                    }
                    .focusable()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, top = 14.dp, end = 16.dp, bottom = 4.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(label, style = MaterialTheme.typography.titleMedium)
                Text(
                    "Press a key or ExpressKey to assign it.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(onClick = dismiss, modifier = Modifier.align(Alignment.End)) {
                    Text("Cancel")
                }
            }
        }
    }
}

private const val FOCUS_FRAMES = 3

@Composable
private fun rememberKeyCaptureFocus(): FocusRequester {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(focusRequester) {
        repeat(FOCUS_FRAMES) {
            withFrameNanos { }
            if (runCatching { focusRequester.requestFocus() }.isSuccess) return@LaunchedEffect
        }
    }
    return focusRequester
}
