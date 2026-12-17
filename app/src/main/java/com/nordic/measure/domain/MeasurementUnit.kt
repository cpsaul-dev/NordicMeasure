package com.nordic.measure.domain

import java.util.Locale

enum class MeasurementUnit(val symbol: String, val areaSymbol: String) {
    CM("cm", "cm²"),
    M("m", "m²"),
    IN("in", "in²"),
    FT("ft", "ft²");

    fun formatDistance(meters: Float): String {
        return when (this) {
            CM -> String.format(Locale.US, "%.1f cm", meters * 100f)
            M -> String.format(Locale.US, "%.2f m", meters)
            IN -> String.format(Locale.US, "%.1f in", meters * 39.3701f)
            FT -> {
                val totalInches = meters * 39.3701f
                val feet = (totalInches / 12f).toInt()
                val inches = totalInches % 12f
                String.format(Locale.US, "%d' %.1f\"", feet, inches)
            }
        }
    }

    fun formatArea(squareMeters: Float): String {
        return when (this) {
            CM -> String.format(Locale.US, "%.0f cm²", squareMeters * 10_000f)
            M -> String.format(Locale.US, "%.2f m²", squareMeters)
            IN -> String.format(Locale.US, "%.1f in²", squareMeters * 1550.0031f)
            FT -> String.format(Locale.US, "%.2f ft²", squareMeters * 10.7639f)
        }
    }

    /** Converts a number typed in this unit (feet as decimal feet) to meters. */
    fun toMeters(value: Float): Float = when (this) {
        CM -> value / 100f
        M -> value
        IN -> value / 39.3701f
        FT -> value / 3.28084f
    }

    /** Volume: liters for cm, m³ for m, and cubic feet for both imperial units. */
    fun formatVolume(cubicMeters: Float): String {
        return when (this) {
            CM -> String.format(Locale.US, "%.1f L", cubicMeters * 1000f)
            M -> String.format(Locale.US, "%.3f m³", cubicMeters)
            IN, FT -> String.format(Locale.US, "%.2f ft³", cubicMeters * 35.3147f)
        }
    }

    companion object {
        fun formatAngle(degrees: Float): String = String.format(Locale.US, "%.1f°", degrees)
    }
}
