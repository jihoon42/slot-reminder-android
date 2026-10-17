plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.slotremind.app"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.slotremind.app"
        minSdk = 26
        targetSdk = 37
        // 1.1 (2): the Home tab and the exam notification kinds. The server plans exam notices only for accounts
        // whose recent installs all report 1.1.0 or later (`AppVersion`), reading the leading number of `app_version`.
        versionCode = 2
        versionName = "1.1"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // The server, for every build type (docs/app-android.md §2). A local server is a one-line change here —
        // README.md, "서버 주소".
        buildConfigField("String", "API_BASE_URL", "\"https://api.slotremind.com/v1\"")
    }

    buildTypes {
        release {
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    lint {
        // Warnings fail the build (docs/app-android.md §10). Versions are raised on purpose in
        // gradle/libs.versions.toml, so "a newer version is available" is not a finding. IconXmlAndPng: the launcher
        // icon is an adaptive XML in mipmap-anydpi beside the legacy PNGs by design (app-android.md §3.3); lint exempts
        // only mipmap-anydpi-v26, which minSdk 26 makes obsolete (ObsoleteSdkInt), and the check only wakes up with a
        // bitmap drawable folder — the widget's drawable-nodpi preview, since 2026-10-18.
        warningsAsErrors = true
        abortOnError = true
        disable += listOf("AndroidGradlePluginVersion", "GradleDependency", "NewerVersionAvailable", "IconXmlAndPng")
    }
}

kotlin {
    compilerOptions {
        // Warnings fail the build (docs/app-android.md §10).
        allWarningsAsErrors.set(true)
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.browser)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)
    implementation(libs.retrofit)
    implementation(libs.retrofit.converter.kotlinx.serialization)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
