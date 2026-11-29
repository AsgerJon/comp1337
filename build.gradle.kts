plugins {
    java
    kotlin("jvm") version "2.3.21"
    id("org.jetbrains.intellij.platform") version "2.2.1"
}

group = "com.asgerjon"
version = "0.1.0"

repositories {
    mavenCentral()
    intellijPlatform {
        defaultRepositories()
    }
}

dependencies {
    intellijPlatform {
        create("PY", "2026.1")
        pluginVerifier()
    }
}

java {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
}

kotlin {
    jvmToolchain(21)
}

intellijPlatform {
    pluginConfiguration {
        ideaVersion {
            sinceBuild = "252"
        }
    }
}

tasks {
    wrapper {
        gradleVersion = "8.10.2"
    }
    buildSearchableOptions {
        enabled = false
    }
}
