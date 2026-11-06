import java.util.Base64

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.roborazzi)
}

// Release signing never comes from the repo. Either ~/.gradle/gradle.properties names the keystore
// (DESK_STORE_FILE, DESK_STORE_PASSWORD, DESK_KEY_ALIAS, DESK_KEY_PASSWORD), or, in a cloud session, the
// environment holds it as DESK_KEYSTORE_B64 (the .p12 in base64) and DESK_STORE_PASSWORD. Without either the
// release build is unsigned, which is fine for checking that it compiles.
fun signingValue(name: String): String? = providers.gradleProperty(name).orNull ?: providers.environmentVariable(name).orNull
val keystorePath: String? = signingValue("DESK_STORE_FILE") ?: providers.environmentVariable("DESK_KEYSTORE_B64").orNull?.let { b64 ->
    val f = layout.buildDirectory.file("signing/release.p12").get().asFile
    f.parentFile.mkdirs()
    f.writeBytes(Base64.getDecoder().decode(b64.trim()))
    f.path
}

android {
    namespace = "app.digestdesk"

    defaultConfig {
        applicationId = "app.digestdesk"
        // A neutral id (no person's name), fixed for good once published.
        versionCode = 6
        versionName = "1.0.2"
        manifestPlaceholders["appLabel"] = "Digest Desk"
        // The public client ID of the app's GitHub OAuth app (device flow). Not a secret. Empty: sign-in by token instead.
        buildConfigField("String", "GITHUB_CLIENT_ID", "\"${providers.gradleProperty("DESK_GITHUB_CLIENT_ID").orElse("").get()}\"")
    }

    signingConfigs {
        if (keystorePath != null) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = signingValue("DESK_STORE_PASSWORD")
                keyAlias = signingValue("DESK_KEY_ALIAS") ?: "desk"
                keyPassword = signingValue("DESK_KEY_PASSWORD") ?: storePassword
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
