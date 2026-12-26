plugins {
    alias(libs.plugins.android.application) apply false
    // AGP ma własną obsługę Kotlina; ta linia tylko podnosi jego wersję.
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
}
