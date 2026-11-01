plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.ofirpaz.digestdesk.core.data"
}

kotlin {
    explicitApi()
}

dependencies {
    api(project(":core:security"))
    // Room's open-helper hook lets SQLCipher encrypt the whole database file, search index included.
    api(libs.androidx.room.runtime)
    api(libs.sqlcipher.android) {
        artifact { type = "aar" }
    }
    implementation(libs.kotlinx.coroutines.core)

    testImplementation(libs.junit)
}
