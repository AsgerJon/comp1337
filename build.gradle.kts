import org.jetbrains.intellij.platform.gradle.IntelliJPlatformType
import org.jetbrains.kotlin.gradle.dsl.JvmDefaultMode

plugins {
  kotlin("jvm") version "2.3.21"
  id("org.jetbrains.intellij.platform") version "2.20.1"
  id("info.solidsoft.pitest") version "1.19.0"
  jacoco
}

group = "com.asgerjon"
version = "0.2.0"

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
      <ul>
        <li>A new settings page. At the top the models, each with its
          download state, where it is saved, and its own Download,
          Cancel and Remove. Then the status in plain words, with a
          Pause button and a field to try completions in. Then your
          history as a list you can look at, edit, delete, import and
          export.</li>
        <li>Pause stops llama-server at once and frees its memory, and
          lasts across restarts until you resume.</li>
        <li>Applying settings starts the model with them right away, and
          a failed start has a Try Again button.</li>
        <li>Faster managed downloads: files come in 16 MiB pieces over 8
          connections at once, and a stalled piece is fetched again.
          One connection to Hugging Face often gave about 1 MB/s. The
          file is looked up once, and the pieces come from the CDN.</li>
        <li>Managed mode: one-click download of a pinned, checksummed
          llama-server and Qwen2.5-Coder model, run on loopback.</li>
        <li>The managed server demands a fresh random API key per start
          (passed by environment, not command line) and has /slots, the
          web UI and cross-origin requests turned off.</li>
        <li>External mode: optional API token, sent as a Bearer token and
          kept in the IDE password storage.</li>
        <li>A plugin icon: the crystal ball that sees your next line, in
          a beret and an orange tie.</li>
        <li>Downloads of older pins are deleted after each install, and
          Settings has a Delete downloaded files button.</li>
        <li>External mode is marked as advanced, with a setup guide linked
          from the settings page and from its error notices.</li>
        <li>Status bar indicator: ready, thinking, downloading, error,
          with the reason in its tooltip.</li>
        <li>Suggestions are cut at the end of the function around the
          caret, and lose a line cut off by the token limit.</li>
        <li>Accepted suggestions are kept locally and shown to the model
          in front of every prompt; managed models get their full 32k
          context for it.</li>
        <li>Fix the prompt being split one character before the caret.</li>
        <li>Debounce typing; stale requests are cancelled, not logged.</li>
        <li>Refuse non-loopback endpoints; validate all settings.</li>
        <li>Warn once per distinct failure instead of failing silently.</li>
        <li>FIM templates for Qwen, StarCoder2, Code Llama, DeepSeek and
          Codestral; trim text that repeats what follows the caret.</li>
      </ul>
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
