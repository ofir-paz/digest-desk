plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.ksp)
    alias(libs.plugins.androidx.room)
}

android {
    namespace = "com.ofirpaz.digestdesk.core.data"
    testOptions.unitTests {
        isIncludeAndroidResources = true
        all {
            // Robolectric's Android 16 runtime needs this on JDK 21.
            it.jvmArgs("--add-exports=java.base/jdk.internal.access=ALL-UNNAMED")
        }
    }
}

// Room writes the database schema to schemas/ so migrations can be tested from version 1 onward.
room {
    schemaDirectory("$projectDir/schemas")
}

kotlin {
    explicitApi()
}

dependencies {
    api(project(":core:model"))
    api(project(":core:security"))
    implementation(libs.jsoup)
    // Room's open-helper hook lets SQLCipher encrypt the whole database file, search index included.
    api(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    api(libs.sqlcipher.android) {
        artifact { type = "aar" }
    }
    implementation(libs.kotlinx.coroutines.core)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
}
