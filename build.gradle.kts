buildscript {
    dependencies {
        // AGP 9 內建 Kotlin，但版本太舊，讀不了 ML Kit GenAI（用 Kotlin 2.4 編譯），在這裡指定較新的版本
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.4.21")
    }
}

plugins {
    id("com.android.application") version "9.5.3" apply false
}
