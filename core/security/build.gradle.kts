plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.ofirpaz.digestdesk.core.security"
}

kotlin {
    explicitApi()
}

dependencies {
    api(libs.tink.android)
    api(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.coroutines.core)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
