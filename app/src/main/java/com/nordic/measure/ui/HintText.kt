package com.nordic.measure.ui

import androidx.annotation.StringRes
import com.nordic.measure.R
import com.nordic.measure.domain.ArHint
import com.nordic.measure.domain.SurfaceKind

@StringRes
fun ArHint.textRes(): Int = when (this) {
    ArHint.MOVE_GENTLY -> R.string.hint_move_gently
    ArHint.TOO_CLOSE -> R.string.hint_too_close
    ArHint.TOO_FAR -> R.string.hint_too_far
    ArHint.UNCERTAIN -> R.string.hint_uncertain
    ArHint.NO_SURFACE -> R.string.hint_no_surface
    ArHint.LOW_LIGHT -> R.string.hint_low_light
    ArHint.EXCESSIVE_MOTION -> R.string.hint_excessive_motion
    ArHint.FEW_FEATURES -> R.string.hint_few_features
    ArHint.CAMERA_UNAVAILABLE -> R.string.hint_camera_unavailable
    ArHint.RESTARTING -> R.string.hint_restarting
}

@StringRes
fun SurfaceKind.textRes(): Int = when (this) {
    SurfaceKind.FLOOR -> R.string.surface_floor
    SurfaceKind.CEILING -> R.string.surface_ceiling
    SurfaceKind.WALL -> R.string.surface_wall
}
