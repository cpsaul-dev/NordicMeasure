package com.nordic.measure.data

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.crashlytics.FirebaseCrashlytics

/**
 * Opt-in anonymous crash reports (Firebase Crashlytics). Collection is disabled in the manifest
 * and only switched on when the user agrees. When the build has no google-services.json the
 * Firebase app does not exist and every call here is a no-op.
 */
object CrashReporting {

    /** True when this build was configured with Firebase (google-services.json present). */
    fun isAvailable(context: Context): Boolean =
        runCatching { FirebaseApp.getApps(context).isNotEmpty() }.getOrDefault(false)

    /** Applies the stored choice; call at startup and whenever the user changes it. */
    fun apply(context: Context, enabled: Boolean) {
        if (!isAvailable(context)) return
        runCatching { FirebaseCrashlytics.getInstance().setCrashlyticsCollectionEnabled(enabled) }
    }
}
