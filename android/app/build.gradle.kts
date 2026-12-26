import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// Klucz podpisu: z pliku keystore.properties (lokalnie) albo ze zmiennych środowiskowych (GitHub Actions).
val signing = Properties().apply {
    rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use(::load)
}

fun signingValue(key: String, env: String): String? =
    signing.getProperty(key) ?: System.getenv(env)?.takeIf { it.isNotBlank() }

val keystorePath = signingValue("storeFile", "KX_KEYSTORE_FILE")

android {
    namespace = "pl.kx.browser"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "pl.kx.browser"
        minSdk = 26
        targetSdk = 36
        versionCode = 7
        versionName = "0.3.0"
        val updateRepo = providers.gradleProperty("kx.updateRepo").get()
        val updateUrl = providers.gradleProperty("kx.updateUrl").orNull
            ?: if (updateRepo.isEmpty()) "" else "https://api.github.com/repos/$updateRepo/releases/latest"
        buildConfigField("String", "UPDATE_URL", "\"$updateUrl\"")
        ndk {
            abiFilters += providers.gradleProperty("kx.abis").get().split(",")
        }
    }

    signingConfigs {
        if (keystorePath != null) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = signingValue("storePassword", "KX_KEYSTORE_PASSWORD")
                keyAlias = signingValue("keyAlias", "KX_KEY_ALIAS") ?: "browserkx"
                keyPassword = storePassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Bez klucza (np. w testach na emulatorze) używany jest klucz deweloperski.
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        // Biblioteki silnika są w APK skompresowane: bez tego plik miałby ponad 300 MB.
        jniLibs.useLegacyPackaging = true
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }

    // Testy paneli rysują prawdziwy ekran, więc potrzebują zasobów aplikacji.
    testOptions.unitTests.isIncludeAndroidResources = true

    lint {
        warningsAsErrors = false
        abortOnError = true
    }
}

val robolectricSdk = configurations.create("robolectricSdk") { isTransitive = false }

dependencies {
    implementation(libs.geckoview)
    implementation(libs.androidx.core)
    implementation(libs.androidx.activity.compose)
    implementation(libs.kotlinx.coroutines)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.icons)
    implementation(libs.haze)
    implementation(libs.haze.blur)
    implementation(libs.tor)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.compose.ui.test)
    testImplementation(libs.kotlinx.coroutines.test)
    debugImplementation(libs.compose.ui.test.manifest)
    robolectricSdk(libs.robolectric.sdk)
}

// Bez tego Robolectric pobiera Androida sam, bez ponawiania i bez pamięci podręcznej Gradle.
val robolectricJars = tasks.register<Sync>("robolectricJars") {
    from(robolectricSdk)
    into(layout.buildDirectory.dir("robolectric"))
}
tasks.withType<Test>().configureEach {
    dependsOn(robolectricJars)
    systemProperty("robolectric.offline", "true")
    systemProperty("robolectric.dependency.dir", robolectricJars.get().destinationDir.path)
}
