import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

val probeClasses = layout.buildDirectory.dir("probe/classes")
val probeAssets = layout.buildDirectory.dir("generated/probeAssets")
val compileAppProbe = tasks.register<JavaCompile>("compileAppProbe") {
    source = fileTree("src/probe/java") { include("*.java") }
    classpath = files(androidComponents.sdkComponents.bootClasspath)
    destinationDirectory = probeClasses
    sourceCompatibility = "21"
    targetCompatibility = "21"
    options.encoding = "UTF-8"
}
val dexAppProbe = tasks.register<JavaExec>("dexAppProbe") {
    dependsOn(compileAppProbe)
    val output = probeAssets.map { it.dir("probe") }
    inputs.dir(probeClasses)
    outputs.dir(output)
    classpath = files(androidComponents.sdkComponents.sdkDirectory.map { it.file("build-tools/${android.buildToolsVersion}/lib/d8.jar") })
    mainClass = "com.android.tools.r8.D8"
    doFirst {
        output.get().asFile.mkdirs()
        args = listOf(
            "--min-api",
            "21",
            "--output",
            output.get().asFile.absolutePath,
            probeClasses.get().file("FlyAppsProbe.class").asFile.absolutePath,
        )
    }
}
android.sourceSets.getByName("main").assets.directories.add(probeAssets.get().asFile.absolutePath)
tasks.named("preBuild").configure { dependsOn(dexAppProbe) }

android {
    namespace = "com.dreammryang.androidutils.flyadb"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.dreammryang.androidutils.flyadb"
        minSdk = 24
        targetSdk = 37
        versionCode = 3
        versionName = "1.2.0"
    }

    val keystoreFile = rootProject.file("keystore/FlyAdb-release-keystore.jks")
    if (keystoreFile.exists()) {
        signingConfigs {
            getByName("debug") {
                storeFile = keystoreFile
                storePassword = localProperties.getProperty("KEYSTORE_STORE_PASSWORD")
                keyAlias = localProperties.getProperty("KEYSTORE_KEY_ALIAS")
                keyPassword = localProperties.getProperty("KEYSTORE_KEY_PASSWORD")
            }
            create("release") {
                storeFile = keystoreFile
                storePassword = localProperties.getProperty("KEYSTORE_STORE_PASSWORD")
                keyAlias = localProperties.getProperty("KEYSTORE_KEY_ALIAS")
                keyPassword = localProperties.getProperty("KEYSTORE_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            if (keystoreFile.exists()) {
                signingConfig = signingConfigs.getByName("release")
            } else {
                // 本地无专用密钥时兜底用 debug 签名，确保本地始终可以执行 ./gradlew installRelease 测试
                signingConfig = signingConfigs.getByName("debug")
            }
        }
        debug {
            // keystore 不存在时使用 Android 默认 debug 签名，不影响开发构建
            if (keystoreFile.exists()) {
                signingConfig = signingConfigs.getByName("debug")
            }
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    packaging {
        resources {
            // Bouncy Castle's Java multi-release OSGi descriptors are not Android runtime resources.
            excludes += "META-INF/versions/9/OSGI-INF/MANIFEST.MF"
            merges += "META-INF/LICENSE.md"
        }
    }
}

base {
    archivesName.set("FlyAdb-v${android.defaultConfig.versionName}")
}

dependencies {
    implementation(project(":core"))
    implementation(project(":scrcpy"))

    implementation(platform(libs.androidx.compose.bom))

    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.animation)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material3.adaptive.navigation.suite)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.kadb)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.okio)
    implementation(libs.timber)

    debugImplementation(libs.androidx.compose.ui.tooling)
}
