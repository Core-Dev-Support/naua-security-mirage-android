plugins {
    kotlin("jvm")
}

group = "com.naua_security_mirage.app"
version = "1.4.3"

kotlin {
    jvmToolchain(17)
}

dependencies {
    api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.7.3")
    api("com.squareup.okhttp3:okhttp:4.12.0")
    api("com.squareup.okhttp3:okhttp-dnsoverhttps:4.12.0")
    api("com.google.code.gson:gson:2.10.1")
}
