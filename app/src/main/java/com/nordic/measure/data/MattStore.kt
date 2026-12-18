package com.nordic.measure.data

import android.content.Context
import com.nordic.measure.domain.MeasurementRecord
import com.nordic.measure.domain.MeasurementUnit
import com.nordic.measure.domain.RecordCodec
import com.nordic.measure.domain.SurfaceColor

/** Small on-device store for what should survive closing the app. */
class MattStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var unit: MeasurementUnit
        get() = MeasurementUnit.entries.firstOrNull { it.name == prefs.getString(KEY_UNIT, null) }
            ?: MeasurementUnit.CM
        set(value) = prefs.edit().putString(KEY_UNIT, value.name).apply()

    var history: List<MeasurementRecord>
        get() = RecordCodec.decodeHistory(prefs.getString(KEY_HISTORY, null))
        set(value) = prefs.edit().putString(KEY_HISTORY, RecordCodec.encodeHistory(value.take(MAX_HISTORY))).apply()

    var savedColors: List<SurfaceColor>
        get() = RecordCodec.decodeColors(prefs.getString(KEY_COLORS, null))
        set(value) = prefs.edit().putString(KEY_COLORS, RecordCodec.encodeColors(value)).apply()

    /** Whether the user allowed anonymous crash reports (off by default). */
    var crashReportsEnabled: Boolean
        get() = prefs.getBoolean(KEY_CRASH_REPORTS, false)
        set(value) = prefs.edit().putBoolean(KEY_CRASH_REPORTS, value).apply()

    /** True once the one-time crash report consent question has been answered. */
    var crashConsentAnswered: Boolean
        get() = prefs.getBoolean(KEY_CRASH_ASKED, false)
        set(value) = prefs.edit().putBoolean(KEY_CRASH_ASKED, value).apply()

    /** Length calibration factor from a known reference (1 = none). */
    var lengthCalibration: Float
        get() = prefs.getFloat(KEY_LENGTH_CAL, 1f)
        set(value) = prefs.edit().putFloat(KEY_LENGTH_CAL, value).apply()

    /** Level "0°" calibration as (pitch, roll) offsets in degrees. */
    var levelTare: Pair<Float, Float>
        get() = prefs.getFloat(KEY_TARE_PITCH, 0f) to prefs.getFloat(KEY_TARE_ROLL, 0f)
        set(value) = prefs.edit()
            .putFloat(KEY_TARE_PITCH, value.first)
            .putFloat(KEY_TARE_ROLL, value.second)
            .apply()

    /** True once the user has completed at least one measurement. */
    var measurementDone: Boolean
        get() = prefs.getBoolean(KEY_MEASURED, false)
        set(value) = prefs.edit().putBoolean(KEY_MEASURED, value).apply()

    /** True once the user has closed the support card; it never shows again. */
    var supportSeen: Boolean
        get() = prefs.getBoolean(KEY_SUPPORT_SEEN, false)
        set(value) = prefs.edit().putBoolean(KEY_SUPPORT_SEEN, value).apply()

    companion object {
        private const val PREFS_NAME = "matt_store"
        private const val KEY_UNIT = "unit"
        private const val KEY_HISTORY = "history"
        private const val KEY_COLORS = "saved_colors"
        private const val KEY_TARE_PITCH = "level_tare_pitch"
        private const val KEY_TARE_ROLL = "level_tare_roll"
        private const val KEY_CRASH_REPORTS = "crash_reports_enabled"
        private const val KEY_CRASH_ASKED = "crash_consent_answered"
        private const val KEY_LENGTH_CAL = "length_calibration"
        private const val KEY_MEASURED = "measurement_done"
        private const val KEY_SUPPORT_SEEN = "support_seen"
        const val MAX_HISTORY = 100
    }
}
