pluginManagement {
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

rootProject.name = "Glimpse"
include(
    ":app",
    ":core:model",
    ":core:assist",
    ":feature:ocr",
    ":feature:barcode",
    ":feature:translate",
    ":feature:search",
    ":feature:search-upload",
    ":feature:overlay",
)
