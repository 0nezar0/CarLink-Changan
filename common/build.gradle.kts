plugins {
    id("com.android.library")
}

android {
    namespace = "com.shilapi.xcertplay.host"
    compileSdk {
        version = release(37)
    }

    buildFeatures {
        buildConfig = true
    }

    defaultConfig {
        minSdk = 19
        multiDexEnabled = true
        val legacyVersionName = providers.gradleProperty("CARLINK_LEGACY_VERSION_NAME").getOrElse("1.0.0-legacy")
        val legacyVersionCode = providers.gradleProperty("CARLINK_LEGACY_VERSION_CODE").map(String::toInt).getOrElse(19001)
        buildConfigField("String", "CARLINK_LEGACY_VERSION_NAME", "\"${legacyVersionName}\"")
        buildConfigField("int", "CARLINK_LEGACY_VERSION_CODE", legacyVersionCode.toString())
        buildConfigField("String", "BASE_ENGINE_NAME", "\"DiPlay-Legacy-Android\"")
        buildConfigField("String", "BASE_ENGINE_VERSION", "\"0.4.25\"")
        buildConfigField("String", "BASE_ENGINE_URL", "\"https://github.com/chery-coder/DiPlay-Legacy-Android\"")
        buildConfigField("String", "BASE_ENGINE_LICENSE", "\"GPL-3.0 / AGPL-3.0\"")
        buildConfigField("String", "CARLINK_REPOSITORY_URL", "\"https://github.com/0nezar0/CarLink-Changan\"")
        buildConfigField("String", "CARLINK_PORT_SOURCE", "\"CarLink CS75 Plus 2023\"")
        buildConfigField("String", "CARLINK_PORT_VERSION", "\"2.5.4\"")
        buildConfigField("int", "CARLINK_PORT_CODE", "10217")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        // The UI suite covers several SDKs and locale-specific resource sandboxes.
        unitTests.all { it.maxHeapSize = "2g" }
    }
}

dependencies {
    api(project(":shared"))
    // The merged Android Auto receiver. :common decides *whether* to start it (phone type +
    // Android-mode switch) and :mobile owns the process it runs in.
    implementation(project(":autoreceiver"))
    implementation("com.google.zxing:core:3.5.3") // the version the receivers use
    // ICCOA CarLink (Xiaomi CarWith / OPPO Car+ / vivo Jovi InCar) contract & receiver.
    api(project(":carlinkcontract"))
    implementation(project(":carlinkreceiver"))
    // OpenHC Huawei HiCar receiver.
    implementation(project(":hicarreceiver"))
    implementation(libs.androidx.activity)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.exoplayer.hls)
    implementation(libs.androidx.media3.ui)
    // OkHttp 3.12 is the last API 19-compatible line. Keep the legacy updater off
    // Android 4.4's system HttpsURLConnection, which can fall back to SSLv3.
    implementation("com.squareup.okhttp3:okhttp-urlconnection:3.12.13")
    testImplementation(libs.junit)
    testImplementation("org.robolectric:robolectric:4.17")
    testImplementation("org.mockito:mockito-core:5.20.0")
    testImplementation(libs.jmdns)
}
