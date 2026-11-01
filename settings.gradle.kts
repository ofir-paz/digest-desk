pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "digest-desk"

include(":app")
include(":core:model")
include(":core:security")
include(":core:data")
include(":core:designsystem")
include(":core:reader")
include(":feature:library")
include(":feature:reader")
