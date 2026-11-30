// Measurement driver for the file editor (GH #312): first editable frame, typing latency and jank on a ~5 MiB
// file. A tiny application used only for its instrumented test (an app module, so the build type can be non-debuggable);
// nothing here ships in :app and no editor code is touched.
// Rerun: editorbench/run.sh (see its header). The pure stat code has a JVM unit test (testBenchmarkUnitTest).
// The device run uses the `benchmark` build type: not debuggable (as the owner's bar is measured), signed with the debug key.
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.tether.editorbench"
    compileSdk = 37
    compileSdkMinor = 2
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    defaultConfig {
        applicationId = "com.tether.editorbench"
        minSdk = 34
        targetSdk = 37
        versionCode = 1
        versionName = "1"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildFeatures { compose = true }
    buildTypes {
        // Not debuggable, so the code is JIT-compiled as in a release app; the debug key signs it.
        create("benchmark") {
            initWith(getByName("debug"))
            isDebuggable = false
            matchingFallbacks += listOf("debug")
        }
    }
    testBuildType = "benchmark"
}

dependencies {
    implementation(project(":core:net"))
    implementation(project(":core:designsystem"))
    implementation(project(":feature:files"))

    val composeBom = platform(libs.androidx.compose.bom)
    implementation(composeBom)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.activity.compose)

    testImplementation(libs.junit)

    androidTestImplementation(composeBom)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation("androidx.test:runner:1.7.0") // AndroidJUnitRunner (in verification-metadata.xml)
    // Declares the host ComponentActivity in the (non-debuggable) benchmark build and in debug.
    add("benchmarkImplementation", libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
