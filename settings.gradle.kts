plugins {
  id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "comp1337"

// Build-time only: a PIT filter for one Kotlin compiler artifact.
include("pitest-kotlin-filter")
