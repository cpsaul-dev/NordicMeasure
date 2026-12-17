package com.nordic.measure.domain

/**
 * Decides when the discreet "support the project" card is shown: once, from the
 * [MIN_LAUNCHES]th launch, and never again after the user has closed it in any way.
 */
object SupportPrompt {
    /** Where the support button leads. Change this to the real Buy Me a Coffee page. */
    const val SUPPORT_URL = "https://www.buymeacoffee.com/CHANGE_ME"

    /** Launches (including the current one) before the card appears. */
    const val MIN_LAUNCHES = 3

    fun shouldShow(launchCount: Int, seen: Boolean): Boolean =
        !seen && launchCount >= MIN_LAUNCHES
}
