package com.nordic.measure.data

import android.content.Context
import com.nordic.measure.BuildConfig
import io.sentry.Sentry
import io.sentry.android.core.SentryAndroid

/**
 * Opt-in anonymous crash reports (Sentry). The SDK never starts by itself (auto-init is off in the
 * manifest); it is initialised only after the user agrees. Builds without a DSN (local builds, PR
 * checks) have crash reporting unavailable and every call here is a no-op.
 */
object CrashReporting {

    /** True when this build carries a Sentry DSN. */
    fun isAvailable(@Suppress("UNUSED_PARAMETER") context: Context): Boolean =
        BuildConfig.SENTRY_DSN.isNotBlank()

    /** Applies the stored choice; call at startup and whenever the user changes it. */
    fun apply(context: Context, enabled: Boolean) {
        if (!isAvailable(context)) return
        runCatching {
            if (enabled) {
                if (!Sentry.isEnabled()) {
                    SentryAndroid.init(context.applicationContext) { o ->
                        o.dsn = BuildConfig.SENTRY_DSN
                        o.release = "com.nordic.measure@${BuildConfig.VERSION_NAME}+${BuildConfig.VERSION_CODE}"
                        // Crashes only: no PII, sessions, tracing, screenshots or breadcrumbs.
                        o.isSendDefaultPii = false
                        o.isEnableAutoSessionTracking = false
                        o.tracesSampleRate = null
                        o.isAttachScreenshot = false
                        o.isAttachViewHierarchy = false
                        o.isEnableUserInteractionBreadcrumbs = false
                        o.isEnableActivityLifecycleBreadcrumbs = false
                        o.isEnableAppLifecycleBreadcrumbs = false
                        o.isEnableAppComponentBreadcrumbs = false
                        o.isEnableSystemEventBreadcrumbs = false
                        o.isEnableNetworkEventBreadcrumbs = false
                    }
                }
            } else if (Sentry.isEnabled()) {
                Sentry.close()
            }
        }
    }
}
