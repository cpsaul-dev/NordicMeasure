package com.nordic.measure.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.nordic.measure.R
import com.nordic.measure.domain.Calibration
import com.nordic.measure.domain.MeasurementUnit

/**
 * Calibrate lengths against something whose real size is known. [measuredMeters] is the raw
 * (uncalibrated) length of the current two-point line, or null when there is none.
 */
@Composable
internal fun CalibrationDialog(
    measuredMeters: Float?,
    unit: MeasurementUnit,
    current: Float,
    onApply: (Float) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    var input by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    // Feet are typed as decimal feet; the other units as shown.
    val inputUnit = if (unit == MeasurementUnit.FT) "ft" else unit.symbol

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.calibrate_length)) },
        text = {
            Column {
                if (measuredMeters != null) {
                    Text(
                        stringResource(R.string.calibrate_explain, unit.formatDistance(measuredMeters)),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = input,
                        onValueChange = {
                            input = it
                            error = false
                        },
                        label = { Text(stringResource(R.string.calibrate_real_length, inputUnit)) },
                        singleLine = true,
                        isError = error,
                        supportingText = if (error) {
                            { Text(stringResource(R.string.calibrate_error)) }
                        } else null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                    )
                } else {
                    Text(stringResource(R.string.calibrate_need_line), style = MaterialTheme.typography.bodyMedium)
                }
            }
        },
        confirmButton = {
            if (measuredMeters != null) {
                TextButton(onClick = {
                    val typed = input.replace(',', '.').toFloatOrNull()
                    val factor = typed?.let { Calibration.factorFor(measuredMeters, unit.toMeters(it)) }
                    if (factor != null) onApply(factor) else error = true
                }) { Text(stringResource(R.string.calibrate_apply)) }
            }
        },
        dismissButton = {
            if (current != 1f) {
                TextButton(onClick = onReset) { Text(stringResource(R.string.calibrate_reset)) }
            } else {
                TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) }
            }
        }
    )
}
