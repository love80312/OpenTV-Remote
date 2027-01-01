plugins { id("com.android.application"); id("org.jetbrains.kotlin.android"); id("org.jetbrains.kotlin.plugin.compose") }
android {
    namespace = "com.luma.remote"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.luma.remote"
        minSdk = 28
        targetSdk = 34
        versionCode = 13
        versionName = "0.9.1"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        manifestPlaceholders["appLabel"] = "OpenTV-Remote"
    }
    buildFeatures { compose = true; buildConfig = true }
    buildTypes {
        getByName("debug") {
            // Install side-by-side with the main app and make the test build obvious in the launcher.
            applicationIdSuffix = ".test"
            versionNameSuffix = "-test"
            manifestPlaceholders["appLabel"] = "OpenTV-Remote 測試版"
            // Match the main branch: keep R8 code shrinking and Android resource shrinking enabled.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // The instrumented test APK is also shrunk; keep the Kotlin runtime used by AndroidX Test.
            testProguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-test-rules.pro")
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    packaging { resources.excludes += setOf("META-INF/DEPENDENCIES", "META-INF/LICENSE*", "META-INF/NOTICE*", "META-INF/versions/9/OSGI-INF/MANIFEST.MF") }
}
dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.bouncycastle:bcpkix-jdk18on:1.78.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    testImplementation("org.json:json:20240303")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    // Compose BOM must also be declared for the androidTest configuration.
    // The main implementation BOM does not assign a version to UI-test artifacts.
    androidTestImplementation(platform("androidx.compose:compose-bom:2024.12.01"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    // AndroidX test internals reference these annotations during R8 instrumentation-test shrinking.
    androidTestImplementation("com.google.errorprone:error_prone_annotations:2.54.0")
    // AndroidX Test uses Kotlin lazy APIs from the instrumentation process.
    androidTestImplementation("org.jetbrains.kotlin:kotlin-stdlib:2.0.21")
    // AndroidX Test Core exposes ListenableFuture in its public API. Gradle may otherwise
    // select Guava's higher 9999.0 empty conflict-marker artifact, which contains no class.
    // Strictly pin the real, minimal interface artifact required by the test runtime.
    androidTestImplementation("com.google.guava:listenablefuture") {
        version {
            strictly("1.0")
            because("AndroidX Test requires the actual ListenableFuture interface; the 9999.0 empty artifact omits it.")
        }
    }
}

// Preset fixture changes must invalidate unit-test results even when Kotlin source is unchanged.
tasks.withType<org.gradle.api.tasks.testing.Test>().configureEach {
    inputs.file(rootProject.file("../shared/canvas-template-fixtures.json"))
    inputs.file(rootProject.file("../shared/ime-edit-fixtures.json"))
}
