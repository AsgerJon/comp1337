import org.jetbrains.intellij.platform.gradle.IntelliJPlatformType
import org.jetbrains.kotlin.gradle.dsl.JvmDefaultMode

plugins {
  kotlin("jvm") version "2.3.21"
  id("org.jetbrains.intellij.platform") version "2.20.1"
  id("info.solidsoft.pitest") version "1.19.0"
  jacoco
}

/**
 * The version in work: the one that the first version heading of the
 * change log names as not released yet. Fails if the change log names
 * none, so a build never guesses what it is a build of.
 */
fun versionInWork(): String {
  val heading = file("CHANGELOG.md").readLines()
    .firstOrNull { it.startsWith("## ") }
    ?: error("CHANGELOG.md has no version heading")
  val named = Regex("""## (\d+\.\d+\.\d+) \(not released yet\)""")
    .matchEntire(heading)
    ?: error(
      "CHANGELOG.md does not say which version is in work: its first " +
        "version heading is '$heading', not '## X.Y.Z (not released yet)'"
    )
  return named.groupValues[1]
}

group = "com.asgerjon"
version = "0.3.1-dev0"

// The release buttons stamp the line above with the version they
// publish. A build made any other way passes -Pdev=<label> and is then
// a development build of the version in work, as in
// 0.3.0-dev70+3c01b9a for -Pdev=70+3c01b9a. The Plugins page of the IDE
// shows that version, so a build can be told from a release and from
// another build, and the IDE does not offer the last release as an
// update to it.
providers.gradleProperty("dev").orNull?.let { label ->
  if (label.isBlank()) error("-Pdev needs a label, as in -Pdev=70+3c01b9a")
  version = "${versionInWork()}-dev$label"
}

repositories {
  mavenCentral()
  intellijPlatform {
    defaultRepositories()
  }
}

dependencies {
  intellijPlatform {
    // Compile against the oldest supported release (2026.1, build 261).
    create("PY", "2026.1")
    pluginVerifier()
  }
  testImplementation(kotlin("test"))
  testImplementation(platform("org.junit:junit-bom:5.13.4"))
  testImplementation("org.junit.jupiter:junit-jupiter")
  testRuntimeOnly("org.junit.platform:junit-platform-launcher")
  pitest(project(":pitest-kotlin-filter"))
}

kotlin {
  jvmToolchain(21)
  compilerOptions {
    // Inherit platform interface defaults as real JVM default methods.
    // Otherwise kotlinc emits forwarding stubs in our classes, and the
    // one for the internal isEditorTypeSupported fails the verifier.
    jvmDefault = JvmDefaultMode.NO_COMPATIBILITY
  }
}

// Kotlin's null-check intrinsics on parameters and Java call results are
// unreachable from Kotlin callers, so every one is an unkillable mutant.
// Dropping them keeps "zero surviving mutants" meaningful.
tasks.compileKotlin {
  compilerOptions {
    freeCompilerArgs.addAll(
      "-Xno-param-assertions",
      "-Xno-call-assertions",
      "-Xno-receiver-assertions",
    )
  }
}

intellijPlatform {
  // Instrumentation only serves Java @NotNull and GUI forms; this plugin
  // has neither, and instrumented copies would hide coverage from JaCoCo.
  instrumentCode = false
  // Indexing one small settings page needs a headless IDE run; skip it.
  buildSearchableOptions = false
  pluginConfiguration {
    ideaVersion {
      sinceBuild = "261"
      untilBuild = provider { null }
    }
    changeNotes = """
      <p><b>0.3.1</b>:</p>
      <ul>
        <li><b>Qwen2.5-Coder 14B</b> can be downloaded as a fourth
          model, for graphics cards with about 20 GB of memory.</li>
      </ul>
      <p><b>0.3.0</b>, the first feature update:</p>
      <ul>
        <li><b>A new settings page</b> in three parts: Models, Status
          and Fine Tuning.</li>
        <li><b>Models</b>: each one on its own line with whether it is
          downloaded, where it is saved, and its own Download, Cancel
          and Remove.</li>
        <li><b>Status</b> in plain words: Running, Starting,
          Downloading, Waiting for a download, Running slowly, Problem
          or Paused, with the reason and the button that fits.</li>
        <li><b>Pause</b> stops llama-server at once, frees its memory,
          and lasts across restarts until you resume. It replaces the
          Enable box.</li>
        <li><b>Try it</b>: a field on the settings page where you type
          and see suggestions, accepted with Tab. Nothing typed there
          is recorded.</li>
        <li><b>Keys</b>: Ctrl+Alt+Right accepts the rest of the suggested
          line, next to Tab for all of it and Ctrl+Right for a word.</li>
        <li><b>Your history</b> as a list of records you can look
          at, edit, delete, import and export. A record is the first
          line of an accepted suggestion with the code in front of
          it.</li>
        <li><b>Uninstalling</b> asks whether the downloaded models
          go too. Keeping them is the default.</li>
        <li><b>Faster downloads</b>: in pieces over 8 connections at
          once, and a stalled piece is fetched again.</li>
        <li>Apply starts the model with the new settings right away,
          and a failed start has a Try Again button.</li>
      </ul>
      <p>
        The details, and earlier versions, are in the
        <a
          href="https://github.com/AsgerJon/comp1337/blob/main/CHANGELOG.md"
        >change log</a>.
      </p>
    """.trimIndent()
  }
  pluginVerification {
    ides {
      create(IntelliJPlatformType.PyCharm, "2026.1")
      create(IntelliJPlatformType.PyCharm, "2026.2")
      create(IntelliJPlatformType.PyCharm, "2026.3")
    }
  }
  signing {
    certificateChain = providers.environmentVariable("CERTIFICATE_CHAIN")
    privateKey = providers.environmentVariable("PRIVATE_KEY")
    password = providers.environmentVariable("PRIVATE_KEY_PASSWORD")
  }
  publishing {
    token = providers.environmentVariable("PUBLISH_TOKEN")
    // The release buttons pass -Pchannel=dev, rc or default.
    channels = providers.gradleProperty("channel")
      .map { listOf(it) }
      .orElse(listOf("default"))
  }
}

// IDE glue: thin adapters over platform types that need a running IDE.
// Every decision they delegate to is in the measured classes.
val ideGlue = listOf(
  "com/asgerjon/comp1337/LocalCompletionProvider*",
  "com/asgerjon/comp1337/LocalModelService*",
  "com/asgerjon/comp1337/Comp1337Configurable*",
  "com/asgerjon/comp1337/WarmupStartupActivity*",
  "com/asgerjon/comp1337/InstallTask*",
  "com/asgerjon/comp1337/AcceptedSuggestionHandler*",
  "com/asgerjon/comp1337/Comp1337StatusWidget*",
  "com/asgerjon/comp1337/PasswordSafeTokenStore*",
  "com/asgerjon/comp1337/AcceptLine*",
  "com/asgerjon/comp1337/AcceptChain*",
  "com/asgerjon/comp1337/PieceUpdates*",
  "com/asgerjon/comp1337/UninstallWatch*",
  "com/asgerjon/comp1337/StartListener*",
  // The settings page: every class in the ui package.
  "com/asgerjon/comp1337/ui/*",
)

jacoco {
  toolVersion = "0.8.16"
}

val measuredClasses = files(
  sourceSets.main.get().output.classesDirs.map {
    fileTree(it) { exclude(ideGlue) }
  }
)

tasks.jacocoTestReport {
  dependsOn(tasks.test)
  classDirectories.setFrom(measuredClasses)
  reports {
    xml.required = true
    html.required = true
  }
}

tasks.jacocoTestCoverageVerification {
  dependsOn(tasks.test)
  classDirectories.setFrom(measuredClasses)
  violationRules {
    rule {
      limit {
        counter = "BRANCH"
        minimum = "1.0".toBigDecimal()
      }
      limit {
        counter = "LINE"
        minimum = "1.0".toBigDecimal()
      }
    }
  }
}

pitest {
  pitestVersion = "1.30.2"
  junit5PluginVersion = "1.2.3"
  targetClasses = setOf("com.asgerjon.comp1337.*")
  excludedClasses = ideGlue.map { it.replace('/', '.') }.toSet()
  // The fuzz tests try thousands of inputs each; running them for every
  // mutant would take hours and kill nothing the other tests do not.
  excludedTestClasses = setOf("com.asgerjon.comp1337.FuzzTest")
  mutators = setOf("STRONGER")
  threads = 8
  mutationThreshold = 100
  coverageThreshold = 100
  timestampedReports = false
  outputFormats = setOf("HTML", "XML")
}

// The platform jars reach the test task through the IntelliJ Platform
// plugin, not testRuntimeClasspath, so PIT's minions need them handed over.
tasks.pitest {
  additionalClasspath.from(tasks.test.map { it.classpath })
  useAdditionalClasspathFile = true
}

tasks {
  wrapper {
    gradleVersion = "9.9.0"
  }
  test {
    useJUnitPlatform()
    finalizedBy(jacocoTestReport)
    // The IDE's PathClassLoader defines classes without a code source,
    // which JaCoCo skips unless told otherwise.
    extensions.configure<JacocoTaskExtension> {
      isIncludeNoLocationClasses = true
      excludes = listOf("jdk.internal.*")
    }
  }
  check {
    dependsOn(jacocoTestCoverageVerification, "pitest")
  }
}
