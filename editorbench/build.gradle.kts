// Measurement driver for the file editor (GH #312): first editable frame, typing latency and jank on a ~5 MiB
// file. A library used only for its instrumented test; nothing here ships in :app and no editor code is touched.
// Rerun: editorbench/run.sh (see its header). The pure stat code has a JVM unit test (testDebugUnitTest).
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.tether.editorbench"
    defaultConfig {
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildFeatures { compose = true }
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

    testImplementation(libs.junit)

    androidTestImplementation(composeBom)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
