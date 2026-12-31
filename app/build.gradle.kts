plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
}

android {
    namespace = "io.github.memorebble.updater"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "io.github.memorebble.updater"
        minSdk = 26
        targetSdk = 36
        versionCode = 12
        versionName = "0.4.5"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }

    // The watch is a program that Android has to unpack to run it.
    packaging.jniLibs.useLegacyPackaging = true
    // F-Droid doesn't accept this block, which only Google can read.
    dependenciesInfo.includeInApk = false
    buildFeatures.compose = true
    testOptions.unitTests.isIncludeAndroidResources = true
    lint.warningsAsErrors = true
    lint.disable += setOf(
        "AndroidGradlePluginVersion", "GradleDependency", "NewerVersionAvailable", "OldTargetApi",
        // The icon is only found in the folder this calls unnecessary.
        "ObsoleteSdkInt",
    )
}

kotlin.jvmToolchain(21)

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    implementation(libs.core.ktx)
    implementation(libs.work.runtime)

    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
    testImplementation(libs.junit)
    testImplementation(libs.json)
    testImplementation(libs.robolectric)
    testImplementation(libs.work.testing)
}
