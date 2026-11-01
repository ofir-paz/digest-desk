plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.ofirpaz.digestdesk.core.designsystem"
    buildFeatures {
        compose = true
    }
}

kotlin {
    explicitApi()
}

dependencies {
    val bom = platform(libs.androidx.compose.bom)
    api(bom)
    api(libs.androidx.compose.ui)
    api(libs.androidx.compose.ui.text)
    api(libs.androidx.compose.foundation)
    api(libs.androidx.compose.material3)
    implementation(libs.androidx.core.ktx)
    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit)
}
