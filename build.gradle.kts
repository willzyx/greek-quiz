plugins {
    alias(libs.plugins.android.application) apply false
    // Puts KGP from the catalog on the classpath (AGP 9 pulls 2.2.x by default)
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
}
