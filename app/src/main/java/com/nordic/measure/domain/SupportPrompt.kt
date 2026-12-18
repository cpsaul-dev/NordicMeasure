package com.nordic.measure.domain

/**
 * Decides when the discreet "support the project" card is shown. It appears at most once, when the
 * app is opened and BOTH conditions hold: the user has already made a measurement, and a prudent
 * time has passed since the first launch. It never interrupts a session in progress and, once
 * closed in any way, never comes back.
 */
object SupportPrompt {
    /** Where the support button leads. Ko-fi page. */
    const val SUPPORT_URL = "https://ko-fi.com/cpsauldev"

    /** Time since the first launch before the card may appear (3 days). */
    const val MIN_DELAY_MILLIS = 3L * 24 * 60 * 60 * 1000

    fun shouldShow(nowMillis: Long, firstLaunchMillis: Long, measured: Boolean, seen: Boolean): Boolean =
        !seen && measured && firstLaunchMillis > 0L && nowMillis - firstLaunchMillis >= MIN_DELAY_MILLIS
}
