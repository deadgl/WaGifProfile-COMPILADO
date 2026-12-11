buildscript {
    dependencies {
        // AGP 9 ships its own Kotlin; pin the Kotlin Gradle plugin to the catalog's version
        classpath(libs.kotlin.gradle.plugin)
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
}
