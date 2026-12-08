# Keep ARCore native & JNI classes
-keep class com.google.ar.core.** { *; }
-dontwarn com.google.ar.core.**

# Keep Kotlin Coroutines & Lifecycle reflection-free
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
