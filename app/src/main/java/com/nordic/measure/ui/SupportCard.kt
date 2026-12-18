package com.nordic.measure.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nordic.measure.R
import com.nordic.measure.domain.SupportPrompt
import com.nordic.measure.ui.theme.BirchWhite
import com.nordic.measure.ui.theme.FjordSlate
import kotlin.math.abs

/**
 * Small, one-line, non-modal card inviting the user to support the project. It never blocks the
 * app: swipe it sideways or tap the X to close it, and it does not come back.
 */
@Composable
internal fun SupportCard(
    onSupport: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    var dragged by remember { mutableFloatStateOf(0f) }
    Surface(
        modifier = modifier
            .padding(horizontal = 24.dp)
            .pointerInput(Unit) {
                val thresholdPx = 72.dp.toPx()
                detectHorizontalDragGestures(
                    onDragEnd = { dragged = 0f },
                    onDragCancel = { dragged = 0f }
                ) { change, amount ->
                    change.consume()
                    dragged += amount
                    if (abs(dragged) > thresholdPx) {
                        dragged = 0f
                        onDismiss()
                    }
                }
            },
        shape = MaterialTheme.shapes.extraLarge,
        color = FjordSlate.copy(alpha = 0.9f),
        border = BorderStroke(1.dp, BirchWhite.copy(alpha = 0.12f)),
        shadowElevation = 4.dp
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                stringResource(R.string.support_body),
                style = MaterialTheme.typography.bodySmall,
                color = BirchWhite.copy(alpha = 0.85f),
                modifier = Modifier.weight(1f, fill = false)
            )
            TextButton(onClick = onSupport) { Text(stringResource(R.string.support_action)) }
            IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                Icon(
                    Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.support_close),
                    tint = BirchWhite.copy(alpha = 0.7f),
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

internal fun openSupportLink(context: Context) {
    try {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(SupportPrompt.SUPPORT_URL))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    } catch (_: ActivityNotFoundException) {
        // No browser installed: nothing to open.
    }
}
