package com.nordic.measure.domain

/**
 * Decides when the discreet "support the project" card is shown: once, from the
 * [MIN_LAUNCHES]th launch, and never again after the user has closed it in any way.
 */
object SupportPrompt {
    /** Where the support button leads. Ko-fi page. */
    const val SUPPORT_URL = "https://ko-fi.com/cpsauldev"

    /** Launches (including the current one) before the card appears. */
    const val MIN_LAUNCHES = 3

    fun shouldShow(launchCount: Int, seen: Boolean): Boolean =
        !seen && launchCount >= MIN_LAUNCHES
}
