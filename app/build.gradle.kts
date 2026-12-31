import java.time.Duration
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// Kept out of the sources: local.properties is not shared. Without a key the movie row stays hidden.
val tmdbKey = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use(::load)
}.getProperty("tmdb.key").orEmpty()

android {
    namespace = "com.shieldlauncher.tv"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "com.shieldlauncher.tv"
        minSdk = 30 // Shield Experience 9 is Android 11
        targetSdk = 37
        versionCode = 10
        versionName = "0.6.1"
        buildConfigField("String", "TMDB_KEY", "\"$tmdbKey\"")
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Sideloaded personal build: signed with this PC's debug key.
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    lint {
        abortOnError = true
        checkReleaseBuilds = false // run explicitly through lintRelease
        disable += "SelectedPhotoAccess" // Android 14+ only; Shields run Android 11
    }
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                it.maxHeapSize = "2g"
                // ./gradlew testDebugUnitTest -Pclip also records frames for a demo clip
                it.systemProperty("clip", providers.gradleProperty("clip").isPresent)
                it.maxParallelForks = 6
                it.forkEvery = 1 // see LauncherTest
                it.timeout.set(Duration.ofSeconds(if (providers.gradleProperty("clip").isPresent) 160 else 150))
                if (!providers.gradleProperty("clip").isPresent) it.exclude("**/Clip*")
                it.systemProperty("robolectric.graphicsMode", "NATIVE")
                it.systemProperty("robolectric.pixelCopyRenderMode", "hardware")
                it.systemProperty("screens.dir", layout.buildDirectory.dir("screens").get().asFile.path)
            }
        }
    }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.foundation)
    implementation(libs.activity.compose)
    implementation(libs.core.ktx)
    implementation(libs.lifecycle.compose)
    implementation(libs.profileinstaller)
    implementation(libs.coroutines.android)
    implementation(libs.serialization.json)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
}
