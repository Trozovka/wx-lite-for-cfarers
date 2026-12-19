plugins {
    id("org.jetbrains.kotlin.jvm")
}

// Draws the chart off the phone. The chart's drawing code has no Android in it
// (see ChartSurface in :core), so this plain-Java module compiles those same
// source files and its tests draw the real chart into PNG pictures with
// java.awt. Not part of any app: nothing here is packed into an APK.
kotlin {
    jvmToolchain(17)
    sourceSets["main"].kotlin {
        srcDir("../core/src/main/java")
        // the files that need Android stay out
        exclude(
            "**/MainActivity.kt",
            "**/AreaWaypointActivity.kt",
            "**/SettingsActivity.kt",
            "**/HowToActivity.kt",
            "**/TabletFit.kt",
            "**/Pages.kt",
            "**/ProShop.kt",
            "**/map/MapCanvasView.kt",
            "**/data/AreaStore.kt",
            "**/data/ForecastRepository.kt",
        )
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}

tasks.withType<Test> {
    // pictures are drawn without a screen
    systemProperty("java.awt.headless", "true")
    // a full download to draw from, when given
    System.getenv("WX_SAMPLE_DIR")?.let { environment("WX_SAMPLE_DIR", it) }
    outputs.upToDateWhen { false }
}
