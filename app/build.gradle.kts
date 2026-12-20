plugins {
    id("com.android.application")
}

android {
    namespace = "dev.local.jatranslator"
    compileSdk = 37

    defaultConfig {
        applicationId = "dev.local.jatranslator"
        minSdk = 34
        targetSdk = 37
        versionCode = 5
        versionName = "2.3"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    packaging {
        // Kuromoji 的兩個 jar 有同名授權檔，保留一份在 APK 裡
        resources.pickFirsts += setOf("META-INF/LICENSE.md", "META-INF/NOTICE.md", "META-INF/CONTRIBUTORS.md")
    }
}

dependencies {
    implementation(project(":core"))
    implementation("com.google.mlkit:translate:17.0.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
}
