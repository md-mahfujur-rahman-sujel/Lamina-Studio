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

rootProject.name = "LaminaAndroid"

include(":app")
include(":core:model")
include(":core:designsystem")
include(":core:database")
include(":core:package-runtime")
include(":core:compatibility")
include(":core:theme-engine")
include(":feature:preview")
include(":feature:launcher")
include(":core:widget-engine")
include(":feature:companion")
include(":core:root-runtime")
include(":feature:marketplace")
