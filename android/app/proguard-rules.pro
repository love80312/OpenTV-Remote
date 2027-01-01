# Certificate algorithms use provider-name lookup; retain the cryptographic provider.
-keep class org.bouncycastle.** { *; }

# AndroidX Test's instrumentation runner loads this Kotlin stdlib facade from the
# target application APK (not only from the separate androidTest APK).
-keep public class kotlin.LazyKt { *; }

# Compose UI-test's IdlingResourceRegistry calls CompletableJob.complete() from
# the separate instrumentation APK. R8 cannot see that cross-APK call, so retain
# the interface and its app-side implementation in the minified target APK.
-keep interface kotlinx.coroutines.CompletableJob { *; }
-keep class kotlinx.coroutines.JobImpl { *; }

# Compose UI-test also references this core coroutine interface across the
# separate instrumentation APK boundary. Keep the declaration and its methods
# in the target APK so the test runtime can resolve it.
-keep interface kotlinx.coroutines.DelayWithTimeoutDiagnostics { *; }

# AndroidX Compose UI tests use Kotlin time APIs from the instrumentation runtime.
# R8 otherwise removes stdlib types that production app code does not call directly.
-keep class kotlin.time.** { *; }

# Compose UI-test's AndroidComposeUiTestEnvironment references the compatibility
# bridge generated for InfiniteAnimationPolicy across the target/test APK boundary.
# Preserve the interface and its generated DefaultImpls class in the target APK.
-keep interface androidx.compose.ui.platform.InfiniteAnimationPolicy { *; }
-keep class androidx.compose.ui.platform.InfiniteAnimationPolicy$DefaultImpls { *; }

-dontwarn javax.naming.**
-dontwarn javax.mail.**
-dontwarn javax.activation.**
