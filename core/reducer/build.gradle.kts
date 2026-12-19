// Pure Kotlin/JVM: the v128 session reducer (fold/) and the derived models built on it.
// Test fixtures (ReducerTestSupport: ev/fold/freshState) are shared with
// other modules' tests via testFixtures(project(":core:reducer")).
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.android.lint)
    alias(libs.plugins.kotlin.serialization)
    `java-test-fixtures`
}

dependencies {
    api(project(":core:protocol"))

    testImplementation(libs.junit)
    // T2.2: ICU collation for the localeCompare-dependent helpers (tests only; see JsCollator).
    testImplementation(libs.icu4j)
}

// T2.1 conformance harness: the vendored parity corpus and the reference events.mjs
// live at the repo root. `-Pparity.only=<glob>` narrows ReducerConformanceTest to
// matching case names; `-Pparity.strict=true` forces the event-type label coverage
// test to fail hard (unit I flips its committed default to strict).
tasks.withType<Test>().configureEach {
    val corpusDir = rootProject.layout.projectDirectory.dir("parity-corpus")
    systemProperty("parity.corpus", corpusDir.asFile.absolutePath)
    inputs.dir(corpusDir).withPropertyName("parityCorpus").withPathSensitivity(PathSensitivity.RELATIVE)
    providers.gradleProperty("parity.only").orNull?.let { systemProperty("parity.only", it) }
    providers.gradleProperty("parity.strict").orNull?.let { systemProperty("parity.strict", it) }
    // T2.1D: FoldAdapterStressTest always reports its timings; `-Pparity.perfAssert=true` also enforces the 2 ms p99 bar (opt-in: wall-clock bars flake on loaded CI).
    providers.gradleProperty("parity.perfAssert").orNull?.let { systemProperty("parity.perfAssert", it) }
    maxHeapSize = "2g"
}

// L8a: the Office sprite sheets (in-house art, copied byte-identical from the web repo's public/office) live in the Office module's assets.
tasks.withType<Test>().configureEach {
    val assets = rootProject.layout.projectDirectory.dir("feature/office/src/main/assets/office")
    systemProperty("office.assets", assets.asFile.absolutePath)
    inputs.dir(assets).withPropertyName("officeAssets").withPathSensitivity(PathSensitivity.RELATIVE)
}
