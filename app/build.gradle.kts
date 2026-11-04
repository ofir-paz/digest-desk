plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.roborazzi)
}

// Release signing comes from ~/.gradle/gradle.properties, never from the repo. If the properties
// are missing the release build is produced unsigned, which is fine for checking that it compiles.
val keystorePath: String? = providers.gradleProperty("DESK_STORE_FILE").orNull

android {
    namespace = "com.ofirpaz.digestdesk"

    defaultConfig {
        applicationId = "com.ofirpaz.digestdesk"
        // The old wrapper app was versionCode 1. Anything 2 or higher installs over it.
        versionCode = 3
        versionName = "0.9.0"
        manifestPlaceholders["appLabel"] = "Digest Desk"
        // The public client ID of the app's GitHub OAuth app (device flow). Not a secret. Empty: sign-in by token instead.
        buildConfigField("String", "GITHUB_CLIENT_ID", "\"${providers.gradleProperty("DESK_GITHUB_CLIENT_ID").orElse("").get()}\"")
    }

    signingConfigs {
        if (keystorePath != null) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = providers.gradleProperty("DESK_STORE_PASSWORD").get()
                keyAlias = providers.gradleProperty("DESK_KEY_ALIAS").get()
                keyPassword = providers.gradleProperty("DESK_KEY_PASSWORD").get()
            }
        }
    }

    buildTypes {
        debug {
            // Installs beside the release app.
            applicationIdSuffix = ".dev"
            manifestPlaceholders["appLabel"] = "Digest Desk (dev)"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
        // Optimised like release (R8, not debuggable), but signed with the debug key and with the dev app id, so it
        // installs over the dev app and keeps its data. Debug builds scroll noticeably worse; use this one to judge
        // smoothness.
        create("preview") {
            initWith(getByName("release"))
            applicationIdSuffix = ".dev"
            manifestPlaceholders["appLabel"] = "Digest Desk (dev)"
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions.unitTests {
        isIncludeAndroidResources = true
        all { it.jvmArgs("--add-exports=java.base/jdk.internal.access=ALL-UNNAMED") }
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

dependencies {
    implementation(project(":core:security"))
    implementation(project(":core:data"))
    implementation(project(":core:designsystem"))
    implementation(project(":core:model"))
    implementation(project(":feature:library"))
    implementation(project(":feature:reader"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.work.runtime)
    implementation(libs.androidx.browser)
    implementation(libs.kotlinx.serialization.json)
    implementation(project(":core:reader"))

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.core)
    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
