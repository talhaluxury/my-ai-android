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

rootProject.name = "MyAI"

include(":app")
include(":core:model", ":core:common", ":core:inference-api", ":core:domain")
include(":core:database", ":core:datastore", ":core:data", ":core:ui")
include(":inference:llama", ":inference:online")
include(":feature:chat", ":feature:conversations", ":feature:models")
include(":feature:settings", ":feature:voice", ":feature:vision")
