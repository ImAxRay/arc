// Plain Kotlin, no Android: logic here can later move to iOS/desktop.
plugins {
    kotlin("jvm")
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    implementation(libs.coroutines.core)
    implementation(libs.serialization.core)
    implementation(libs.tinypinyin)
    implementation(libs.kuromoji.ipadic)
    testImplementation(libs.junit)
}
