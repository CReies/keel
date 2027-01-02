plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose)
    alias(libs.plugins.serialization)
    alias(libs.plugins.detekt)
}

/** The server and the app share their version: it is only written in Cargo.toml. */
val keelVersion: String =
    providers.fileContents(rootProject.layout.projectDirectory.file("../Cargo.toml")).asText
        .map { Regex("""(?m)^version = "(\d+\.\d+\.\d+)"""").find(it)!!.groupValues[1] }
        .get()

android {
    namespace = "io.creies.keel"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "io.creies.keel"
        minSdk = 35
        // From 37 on, reaching the local network asks for one more permission.
        targetSdk = 36
        versionCode = keelVersion.split(".").fold(0) { all, n -> all * 1000 + n.toInt() }
        versionName = keelVersion
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "KEEL_VERSION", "\"$keelVersion\"")
        buildConfigField("String", "TEST_NOTICES", "\"\"")
    }

    signingConfigs {
        // Not a secret: it only signs test builds, which are installed apart from the real app.
        create("test") {
            storeFile = file("test.keystore")
            storePassword = "android"
            keyAlias = "test"
            keyPassword = "android"
        }
        create("release") {
            storeFile = providers.environmentVariable("KEEL_KEYSTORE").orNull?.let(::file)
            storePassword = providers.environmentVariable("KEEL_KEYSTORE_PASSWORD").orNull
            keyAlias = "keel"
            keyPassword = storePassword
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "native.pro")
            testProguardFiles("native-test.pro")
            signingConfig = signingConfigs.getByName("release").takeIf { it.storeFile != null }
        }
        // The same as the real one, but signed for tests and installed next to it.
        create("preview") {
            initWith(getByName("release"))
            matchingFallbacks += "release"
            applicationIdSuffix = ".prueba"
            // The tests play the bank from their own app.
            buildConfigField("String", "TEST_NOTICES", "\"io.creies.keel.e2e\"")
            versionNameSuffix = "-prueba" + (providers.environmentVariable("GITHUB_RUN_NUMBER").orNull?.let { ".$it" } ?: "")
            signingConfig = signingConfigs.getByName("test")
        }
    }
    testBuildType = "preview"

    buildFeatures {
        buildConfig = true
        compose = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
    // Those of `res/xml/locales.xml`. The texts of Keel are in `languages`, which the web and the server share.
    androidResources {
        localeFilters += listOf("es", "en", "fr", "de", "ru")
    }
    sourceSets["main"].assets.srcDir("../../languages")
}

detekt {
    source.from(rootProject.file("e2e/src/main/kotlin"))
    config.setFrom(rootProject.file("detekt.yml"))
}
// Together with the unit tests: whoever runs them also learns this.
tasks.matching { it.name == "testPreviewUnitTest" }.configureEach { finalizedBy("detekt") }

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.activity)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.core)
    implementation(libs.coroutines)
    implementation(libs.lifecycle.viewmodel)
    implementation(libs.okhttp)
    implementation(libs.profileinstaller)
    implementation(libs.serialization)
    implementation(libs.work)

    "previewImplementation"("com.google.android.gms:play-services-auth:22.0.0")
    androidTestImplementation(libs.test.junit)
    androidTestImplementation(libs.test.runner)

    testImplementation(libs.coroutines.test)
    testImplementation(libs.junit)
    testImplementation(libs.mockwebserver)
}
