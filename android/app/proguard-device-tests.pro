# Only used when building for device tests (-PtestBuildType) and for the test
# APK itself. The test APK shares these classes with the app instead of
# carrying its own copy.
-dontobfuscate
-dontwarn **
-keep class kotlin.** { *; }
-keep class androidx.annotation.** { *; }
-keep class androidx.concurrent.** { *; }
-keep class androidx.core.content.ContextCompat { *; }
-keep class androidx.lifecycle.** { *; }
-keep class androidx.tracing.** { *; }
-keep class com.google.common.util.concurrent.** { *; }
-keep class com.minimallauncher.service.** { *; }
