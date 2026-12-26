pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        google()
        mavenCentral()
        maven("https://maven.mozilla.org/maven2") {
            content { includeGroup("org.mozilla.geckoview") }
        }
    }
}

rootProject.name = "BrowserKX"
include(":app")

// Udawana usługa mowy dla testu na emulatorze. Nie wchodzi do aplikacji.
include(":fakespeech")
project(":fakespeech").projectDir = file("e2e/fakespeech")
