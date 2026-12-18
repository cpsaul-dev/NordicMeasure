package com.nordic.measure.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nordic.measure.R
import com.nordic.measure.ui.theme.BirchWhite
import com.nordic.measure.ui.theme.FjordSlate

/** Public privacy policy (GitHub Pages, served from /docs). Must match the URL given to Google Play. */
internal const val PRIVACY_POLICY_URL = "https://cpsaul-dev.github.io/NordicMeasure/privacy.html"

/** Round "i" button that sits to the right of the tab pill. */
@Composable
internal fun PrivacyInfoButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.size(46.dp),
        shape = CircleShape,
        color = FjordSlate.copy(alpha = 0.88f),
        border = BorderStroke(1.dp, BirchWhite.copy(alpha = 0.14f)),
        shadowElevation = 8.dp,
        onClick = onClick
    ) {
        Icon(
            imageVector = Icons.Rounded.Info,
            contentDescription = stringResource(R.string.privacy_info_button),
            tint = BirchWhite.copy(alpha = 0.88f),
            modifier = Modifier
                .size(46.dp)
                .padding(11.dp)
        )
    }
}

/** Short summary of what the app does with data, with a link to the full policy. */
@Composable
internal fun PrivacyInfoDialog(onDismiss: () -> Unit, onOpenPolicy: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.privacy_title)) },
        text = {
            Column {
                Text(stringResource(R.string.privacy_summary), style = MaterialTheme.typography.bodyMedium)
            }
        },
        confirmButton = {
            TextButton(onClick = onOpenPolicy) { Text(stringResource(R.string.privacy_open_policy)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.privacy_close)) }
        }
    )
}

internal fun openPrivacyPolicy(context: Context) {
    try {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(PRIVACY_POLICY_URL)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    } catch (_: ActivityNotFoundException) {
        // No browser installed: nothing to open.
    }
}
