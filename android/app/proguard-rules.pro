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

-dontwarn javax.naming.**
-dontwarn javax.mail.**
-dontwarn javax.activation.**
