package com.nordic.measure.domain

/**
 * Decides when the discreet "support the project" card is shown. It appears at most once, when the
 * app is opened after the user has already made a measurement. It never interrupts a session in
 * progress and, once closed in any way, never comes back.
 */
object SupportPrompt {
    /** Where the support button leads. Ko-fi page. */
    const val SUPPORT_URL = "https://ko-fi.com/cpsauldev"

    fun shouldShow(measured: Boolean, seen: Boolean): Boolean = measured && !seen
}
