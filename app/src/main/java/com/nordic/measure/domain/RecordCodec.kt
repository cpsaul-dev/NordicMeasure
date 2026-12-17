package com.nordic.measure.domain

import java.util.Locale

/**
 * Plain-text storage format for history and saved colors (one item per line, tab-separated), so it
 * needs no JSON library and can be unit-tested on the JVM. Unknown or broken lines are skipped.
 */
object RecordCodec {

    fun encodeHistory(records: List<MeasurementRecord>): String = records.joinToString("\n") { r ->
        listOf(
            r.id.toString(),
            r.result.kind.name,
            r.pointCount.toString(),
            r.timestampMillis.toString(),
            r.result.values.joinToString(",") { String.format(Locale.US, "%.6f", it) }
        ).joinToString("\t")
    }

    fun decodeHistory(text: String?): List<MeasurementRecord> =
        text.orEmpty().lineSequence().mapNotNull { line ->
            val f = line.split('\t')
            if (f.size != 5) return@mapNotNull null
            val kind = ResultKind.entries.firstOrNull { it.name == f[1] } ?: return@mapNotNull null
            val values = f[4].split(',').map { it.toFloatOrNull() ?: return@mapNotNull null }
            MeasurementRecord(
                id = f[0].toLongOrNull() ?: return@mapNotNull null,
                result = MeasureResult(kind, values),
                pointCount = f[2].toIntOrNull() ?: return@mapNotNull null,
                timestampMillis = f[3].toLongOrNull() ?: return@mapNotNull null
            )
        }.toList()

    fun encodeColors(colors: List<SurfaceColor>): String = colors.joinToString(",") { it.hex }

    fun decodeColors(text: String?): List<SurfaceColor> =
        text.orEmpty().split(',').mapNotNull { parseHex(it.trim()) }

    fun parseHex(hex: String): SurfaceColor? {
        if (hex.length != 7 || hex[0] != '#') return null
        val v = hex.substring(1).toIntOrNull(16) ?: return null
        return SurfaceColor((v shr 16) and 0xFF, (v shr 8) and 0xFF, v and 0xFF)
    }
}
