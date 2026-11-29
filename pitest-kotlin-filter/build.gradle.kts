plugins {
  java
}

repositories {
  mavenCentral()
}

java {
  toolchain {
    languageVersion = JavaLanguageVersion.of(21)
  }
}

dependencies {
  // Provided by PIT itself at mutation-analysis time.
  compileOnly("org.pitest:pitest-entry:1.30.2")
}
