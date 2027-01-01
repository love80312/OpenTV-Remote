# Certificate algorithms use provider-name lookup; retain the cryptographic provider.
-keep class org.bouncycastle.** { *; }

# AndroidX Test's instrumentation runner loads this Kotlin stdlib facade from the
# target application APK (not only from the separate androidTest APK).
-keep public class kotlin.LazyKt { *; }

-dontwarn javax.naming.**
-dontwarn javax.mail.**
-dontwarn javax.activation.**
