package com.nordic.measure.domain

/**
 * Decides when the discreet "support the project" card is shown. The card never appears on the
 * first launches, and after it is dismissed it stays away for [SNOOZE_MS].
 */
object SupportPrompt {
    /** Where the support button leads. Change this to the real Buy Me a Coffee page. */
    const val SUPPORT_URL = "https://www.buymeacoffee.com/CHANGE_ME"

    /** Launches (including the current one) before the card may appear. */
    const val MIN_LAUNCHES = 3

    /** How long "Ahora no" / opening the link silences the card (14 days). */
    const val SNOOZE_MS = 14L * 24 * 60 * 60 * 1000

    /** [snoozedUntilMs] is 0 when never dismissed; [Long.MAX_VALUE] means "never again". */
    fun shouldShow(launchCount: Int, snoozedUntilMs: Long, nowMs: Long): Boolean =
        launchCount >= MIN_LAUNCHES && nowMs >= snoozedUntilMs

    fun snoozeUntil(nowMs: Long): Long = nowMs + SNOOZE_MS

    const val NEVER_AGAIN: Long = Long.MAX_VALUE
}
