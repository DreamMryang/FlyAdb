plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.dreammryang.androidutils.flyadb.scrcpy"
    compileSdk = 37

    defaultConfig {
        minSdk = 24
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
}

dependencies {
    implementation(project(":core"))
    implementation(libs.kadb)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.okio)
}
