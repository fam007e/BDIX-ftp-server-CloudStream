import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application") version "9.1.1"
    id("org.jetbrains.kotlin.plugin.serialization") version "2.4.0"
}

android {
    namespace = "com.fam007e.aniyomicompat"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.fam007e.aniyomicompat"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_11)
        freeCompilerArgs.add("-Xcontext-parameters")
    }
}

dependencies {
    // Provided by CloudStream at runtime. CloudStream's copy wins over ours, so never bundle these.
    compileOnly(files("libs/cloudstream.jar")) // downloaded by CI
    compileOnly("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    compileOnly("org.jetbrains.kotlinx:kotlinx-serialization-json:1.11.0")
    compileOnly("com.squareup.okhttp3:okhttp:5.3.2")
    compileOnly("org.jsoup:jsoup:1.22.1")
    compileOnly("androidx.preference:preference:1.2.1")

    // Not in CloudStream, so shipped inside the APK.
    implementation("com.github.null2264.injekt:injekt-core:4135455a2a")
    implementation("io.reactivex:rxjava:1.3.8")
    implementation("app.cash.quickjs:quickjs-android:0.9.2")
    implementation("org.nanohttpd:nanohttpd:2.3.1")
    implementation("com.squareup.logcat:logcat:0.4")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json-okio:1.11.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-protobuf:1.11.0")
    implementation("com.squareup.okhttp3:okhttp-brotli:5.3.2")
}
