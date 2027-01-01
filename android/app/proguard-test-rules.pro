# androidx.test:monitor loads kotlin.LazyKt from the instrumentation runtime.
# Keep only the reflectively loaded facade instead of retaining the whole Kotlin package.
-keep class kotlin.LazyKt { *; }

# Compose UI-test's UnconfinedTestDispatcher references Kotlin time classes.
# Retain these in the separately shrunk instrumentation APK as well.
-keep class kotlin.time.** { *; }

# Compose UI-test's AndroidComposeUiTestEnvironment references the compatibility
# bridge generated for InfiniteAnimationPolicy. Keep it in the instrumentation APK too.
-keep interface androidx.compose.ui.platform.InfiniteAnimationPolicy { *; }
-keep class androidx.compose.ui.platform.InfiniteAnimationPolicy$DefaultImpls { *; }

# AndroidX Test Core exposes ListenableFuture in public method signatures.
# R8 may remove this compile-time dependency because the app does not call it directly,
# but AndroidX Test resolves it when the instrumentation runtime loads those classes.
-keep interface com.google.common.util.concurrent.ListenableFuture { *; }
