plugins {
    alias(libs.plugins.android.test)
}

/** Drives the installed app from outside, exactly as it is delivered. */
android {
    namespace = "io.creies.keel.e2e"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }
    targetProjectPath = ":app"
    experimentalProperties["android.experimental.self-instrumenting"] = true

    defaultConfig {
        minSdk = 35
        targetSdk = 36
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildTypes {
        create("preview") {
            isDebuggable = true
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

androidComponents {
    beforeVariants { it.enable = it.buildType == "preview" }
}

dependencies {
    implementation(libs.test.junit)
    implementation(libs.test.runner)
    implementation(libs.uiautomator)
}
