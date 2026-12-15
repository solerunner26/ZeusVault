# Staging only: keep the app's own classes so instrumented tests can call them.
-keep class com.zeusvault.** { *; }
# The test APK links against these by name (Compose test, coroutines, AndroidX test).
-keep class androidx.** { *; }
-keep class kotlin.** { *; }
-keep class kotlinx.** { *; }
-dontwarn org.junit.**
