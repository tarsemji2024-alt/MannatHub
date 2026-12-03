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

rootProject.name = "MannatHub"
include(":app")
if (file("engineer").exists()) include(":engineer")   // इंजीनियर फ़ोल्डर न हो तो सिर्फ़ मुख्य ऐप बनेगा
