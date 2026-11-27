pluginManagement {
    includeBuild("build-logic")
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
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

rootProject.name = "PambiLabs-Android"

include(":app")
include(":core:designsystem")
include(":core:i18n")
include(":core:database")
include(":core:data")
include(":core:security")
include(":core:emergency")
include(":feature:onboarding")
include(":feature:chat")
include(":feature:task")
include(":feature:approval")
include(":feature:explore")
include(":feature:scam")
include(":feature:vault")
include(":feature:settings")
include(":feature:bubble")
include(":feature:health")
include(":feature:family")
