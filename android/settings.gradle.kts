pluginManagement {
    repositories {
        google()
        // Kopia Maven Central prowadzona przez Google. Sam Maven Central odmawia czasem maszynom GitHuba („Too Many Requests”).
        maven("https://maven-central.storage-download.googleapis.com/maven2")
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        google()
        maven("https://maven-central.storage-download.googleapis.com/maven2")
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
