package com.nordic.measure.ui

import android.content.Context
import com.nordic.measure.R
import com.nordic.measure.domain.MeasureResult
import com.nordic.measure.domain.MeasurementUnit
import com.nordic.measure.domain.ResultKind

/** Turns a [MeasureResult] into the text shown in the banner, the history and shared messages. */
object ResultText {

    fun format(context: Context, result: MeasureResult, unit: MeasurementUnit): String {
        val v = result.values
        return when (result.kind) {
            ResultKind.TOTAL -> context.getString(R.string.result_total, unit.formatDistance(v[0]))
            ResultKind.AREA -> context.getString(R.string.result_area, unit.formatArea(v[0]))
            ResultKind.HEIGHT -> context.getString(R.string.result_height, unit.formatDistance(v[0]))
            ResultKind.RECT -> context.getString(
                R.string.result_rect,
                unit.formatDistance(v[0]),
                unit.formatDistance(v[1]),
                unit.formatArea(v[2]),
                unit.formatDistance(v[3])
            )
            ResultKind.BOX -> context.getString(
                R.string.result_box,
                unit.formatDistance(v[0]),
                unit.formatDistance(v[1]),
                unit.formatDistance(v[2]),
                unit.formatVolume(v[3])
            )
        }
    }

    fun shareText(context: Context, result: MeasureResult, unit: MeasurementUnit): String =
        format(context, result, unit) + "\n— " + context.getString(R.string.share_measurement_footer)
}
