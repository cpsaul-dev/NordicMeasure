plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.roborazzi)
    alias(libs.plugins.sentry)
}

// Reads a value from the environment (CI secrets) or ~/.gradle/gradle.properties.
fun signingValue(name: String): String? =
    System.getenv(name)?.takeIf { it.isNotBlank() }
        ?: providers.gradleProperty(name).orNull?.takeIf { it.isNotBlank() }

android {
    namespace = "com.nordic.measure"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.nordic.matt"
        minSdk = 26
        targetSdk = 36
        versionCode = 17
        versionName = "1.11.2"

        // Sentry DSN comes from the environment (CI: Infisical secret SENTRY_DSN) or ~/.gradle/gradle.properties,
        // never from the repo. Empty = crash reporting unavailable in this build.
        buildConfigField("String", "SENTRY_DSN", "\"${signingValue("SENTRY_DSN") ?: ""}\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // Release signing is configured only when the keystore and all credentials are provided,
    // via environment variables (CI secrets) or ~/.gradle/gradle.properties. Never commit passwords here.

    val releaseKeystore = file("matt-release.jks")
    val keystorePassword = signingValue("KEYSTORE_PASSWORD")
    val releaseKeyAlias = signingValue("KEY_ALIAS")
    val releaseKeyPassword = signingValue("KEY_PASSWORD")
    val hasReleaseSigning = releaseKeystore.exists() &&
        keystorePassword != null && releaseKeyAlias != null && releaseKeyPassword != null

    if (hasReleaseSigning) {
        signingConfigs.create("release") {
            storeFile = releaseKeystore
            storePassword = keystorePassword
            keyAlias = releaseKeyAlias
            keyPassword = releaseKeyPassword
        }
    } else if (
        System.getenv("CI") == "true" &&
        gradle.startParameter.taskNames.any { it.contains("release", ignoreCase = true) }
    ) {
        // Only release builds need the real key; PR checks (tests, lint, debug) run without secrets.
        throw GradleException(
            "Release signing is not configured on CI: matt-release.jks, KEYSTORE_PASSWORD, " +
                "KEY_ALIAS and KEY_PASSWORD are all required."
        )
    } else {
        logger.warn(
            "WARNING: Release signing not configured; release builds will be signed with the " +
                "DEBUG key and cannot update installs from GitHub Releases."
        )
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = if (hasReleaseSigning) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // Native symbol table (ARCore libs) goes inside the AAB so Google Play can symbolicate
            // native crashes and stops warning about missing debug symbols.
            ndk {
                debugSymbolLevel = "SYMBOL_TABLE"
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        // Robolectric screenshot tests (Roborazzi) need the merged resources.
        unitTests.isIncludeAndroidResources = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

// Uploads the R8 mapping so Sentry can de-obfuscate stack traces. The auth token is read from the
// environment (CI: Infisical secret SENTRY_AUTH_TOKEN) and never stored in the repo; without it
// nothing is uploaded and the build is unaffected.
sentry {
    val canUpload = signingValue("SENTRY_AUTH_TOKEN") != null &&
        signingValue("SENTRY_ORG") != null && signingValue("SENTRY_PROJECT") != null
    org.set(signingValue("SENTRY_ORG"))
    projectName.set(signingValue("SENTRY_PROJECT"))
    authToken.set(signingValue("SENTRY_AUTH_TOKEN"))
    autoUploadProguardMapping.set(canUpload)
    includeProguardMapping.set(canUpload)
    includeSourceContext.set(false)
    // The SDK is initialised manually after consent; keep the plugin from adding anything else.
    autoInstallation.enabled.set(false)
    tracingInstrumentation.enabled.set(false)
    telemetry.set(false)
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.google.ar.core)
    implementation(libs.sentry.android)

    testImplementation(libs.junit)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.roborazzi.junit.rule)
    testImplementation(libs.androidx.ui.test.junit4)
    debugImplementation(libs.androidx.ui.test.manifest)
    debugImplementation(libs.androidx.ui.tooling)
}
