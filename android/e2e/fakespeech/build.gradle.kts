plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "pl.kx.fakespeech"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    defaultConfig {
        minSdk = 26
        targetSdk = 36
    }
}
