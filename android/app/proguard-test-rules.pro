# androidx.test:monitor loads kotlin.LazyKt from the instrumentation runtime.
# Keep only the reflectively loaded facade instead of retaining the whole Kotlin package.
-keep class kotlin.LazyKt { *; }
