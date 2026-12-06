package com.asgerjon.comp1337

import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame

class ManagedCatalogTest {
  @Test
  fun serverModes() {
    assertEquals(listOf("managed", "external"), ServerMode.ids)
    assertEquals(
      "managed: comp1337 downloads and runs llama-server",
      ServerMode.MANAGED.label,
    )
    assertEquals(
      "external (advanced): your own LM Studio / Ollama / llama-server",
      ServerMode.EXTERNAL.label,
    )
    assertEquals(
      "https://github.com/AsgerJon/comp1337#external-mode",
      ServerMode.EXTERNAL_GUIDE,
    )
    assertSame(ServerMode.MANAGED, ServerMode.fromId("managed"))
    assertSame(ServerMode.EXTERNAL, ServerMode.fromId("external"))
    val e = assertFailsWith<Comp1337Exception> { ServerMode.fromId("x") }
    assertEquals(
      "Unknown server mode 'x'; expected one of [managed, external]",
      e.reason,
    )
  }

  private fun assertArtifact(
    a: Artifact,
    url: String,
    file: String,
    size: Long,
    sha: String,
  ) {
    assertEquals(url, a.url)
    assertEquals(file, a.fileName)
    assertEquals(size, a.size)
    assertEquals(sha, a.sha256)
  }

  @Test
  fun managedModelsArePinned() {
    val hf = "https://huggingface.co/ggml-org/"
    assertArtifact(
      ManagedModel.QWEN_0_5B.artifact,
      hf + "Qwen2.5-Coder-0.5B-Q8_0-GGUF/resolve/" +
        "5788aee90e725673490be18f553d234feaa8303d/" +
        "qwen2.5-coder-0.5b-q8_0.gguf",
      "qwen2.5-coder-0.5b-q8_0.gguf",
      531_068_128,
      "d0f8cd6c49bab52a0abdbe47948518b1f4d9b1a8a2a6825099cea31cea10ac56",
    )
    assertArtifact(
      ManagedModel.QWEN_1_5B.artifact,
      hf + "Qwen2.5-Coder-1.5B-Q8_0-GGUF/resolve/" +
        "8be1b8a895a84beea772817caaa71eba6b6e0d07/" +
        "qwen2.5-coder-1.5b-q8_0.gguf",
      "qwen2.5-coder-1.5b-q8_0.gguf",
      1_646_573_056,
      "29871c94d15727a6e243f79a37113d4ae625a6215b5e800bf41a23af2da32832",
    )
    assertArtifact(
      ManagedModel.QWEN_7B.artifact,
      hf + "Qwen2.5-Coder-7B-Q8_0-GGUF/resolve/" +
        "bca77e0a8c88fc224882bcc404170c3ef17efacc/" +
        "qwen2.5-coder-7b-q8_0.gguf",
      "qwen2.5-coder-7b-q8_0.gguf",
      8_098_525_600,
      "0ef48dc94a3c551a6736ac2601de38413dc9aa9318534b16e8baee08290a4aaf",
    )
    assertArtifact(
      ManagedModel.QWEN_14B.artifact,
      hf + "Qwen2.5-Coder-14B-Q8_0-GGUF/resolve/" +
        "ce12967dd30ed25e6d25a8c80422be7d30b672f3/" +
        "qwen2.5-coder-14b-q8_0.gguf",
      "qwen2.5-coder-14b-q8_0.gguf",
      15_701_597_984,
      "7101956845544551cb590b7dee3eaa4da7175d19fd60ff1a67ece0163a309b24",
    )
  }

  @Test
  fun managedModelIdsAndLabels() {
    assertEquals(
      listOf(
        "qwen2.5-coder-0.5b",
        "qwen2.5-coder-1.5b",
        "qwen2.5-coder-7b",
        "qwen2.5-coder-14b",
      ),
      ManagedModel.ids,
    )
    assertEquals(
      listOf(
        "Qwen2.5-Coder 0.5B, 531 MB (fine on CPU)",
        "Qwen2.5-Coder 1.5B, 1.6 GB (default, about 3 GB VRAM)",
        "Qwen2.5-Coder 7B, 8.1 GB (needs about 10 GB VRAM)",
        "Qwen2.5-Coder 14B, 16 GB (needs about 20 GB VRAM)",
      ),
      ManagedModel.entries.map { it.label },
    )
    assertEquals(
      listOf(
        "Qwen2.5-Coder 0.5B",
        "Qwen2.5-Coder 1.5B",
        "Qwen2.5-Coder 7B",
        "Qwen2.5-Coder 14B",
      ),
      ManagedModel.entries.map { it.title },
    )
    assertEquals(
      listOf(
        "fine on CPU",
        "default, about 3 GB VRAM",
        "needs about 10 GB VRAM",
        "needs about 20 GB VRAM",
      ),
      ManagedModel.entries.map { it.hint },
    )
    assertEquals(
      listOf("531 MB", "1.6 GB", "8.1 GB", "16 GB"),
      ManagedModel.entries.map { it.size },
    )
    for (m in ManagedModel.entries) assertSame(m, ManagedModel.fromId(m.id))
    val e = assertFailsWith<Comp1337Exception> { ManagedModel.fromId("3b") }
    assertEquals(
      "Unknown managed model '3b'; expected one of " +
        "[qwen2.5-coder-0.5b, qwen2.5-coder-1.5b, qwen2.5-coder-7b, " +
        "qwen2.5-coder-14b]",
      e.reason,
    )
  }

  @Test
  fun managedModelsHaveTheirContexts() {
    assertEquals(
      listOf(32_768, 32_768, 16_384, 16_384),
      ManagedModel.entries.map { it.contextTokens },
    )
  }

  @Test
  fun platformDetection() {
    val cases = listOf(
      Triple("Linux", "amd64", Platform.LINUX_X64),
      Triple("linux", "x86_64", Platform.LINUX_X64),
      Triple("Linux", "aarch64", Platform.LINUX_ARM64),
      Triple("Mac OS X", "aarch64", Platform.MAC_ARM64),
      Triple("MAC OS X", "ARM64", Platform.MAC_ARM64),
      Triple("Mac OS X", "x86_64", Platform.MAC_X64),
      Triple("Windows 11", "amd64", Platform.WINDOWS_X64),
      Triple("windows 10", "AMD64", Platform.WINDOWS_X64),
      Triple("Windows 11", "aarch64", Platform.WINDOWS_ARM64),
    )
    for ((os, arch, expected) in cases) {
      assertSame(expected, Platform.detect(os, arch), "$os/$arch")
    }
  }

  @Test
  fun unsupportedPlatformsAreRefused() {
    for ((os, arch) in listOf("Linux" to "riscv64", "FreeBSD" to "amd64")) {
      val e = assertFailsWith<Comp1337Exception> {
        Platform.detect(os, arch)
      }
      assertEquals(
        "Managed mode has no llama-server build for $os/$arch; switch " +
          "to external mode and run your own server",
        e.reason,
      )
    }
  }

  @Test
  fun platformLabels() {
    assertEquals(
      listOf(
        "Linux x64",
        "Linux arm64",
        "macOS Apple silicon",
        "macOS Intel",
        "Windows x64",
        "Windows arm64",
      ),
      Platform.entries.map { it.label },
    )
  }

  @Test
  fun serverBuildsArePinned() {
    val base = "https://github.com/ggml-org/llama.cpp/releases/download/" +
      "b12370/"
    val expected = mapOf(
      Platform.LINUX_X64 to Triple(
        "llama-b12370-bin-ubuntu-vulkan-x64.tar.gz",
        36_185_398L,
        "f30b2f53d7bf21a1ed9bdd92c085b1108223110981a5cc89f46f09e8ad94dea6",
      ),
      Platform.LINUX_ARM64 to Triple(
        "llama-b12370-bin-ubuntu-vulkan-arm64.tar.gz",
        29_459_747L,
        "c5d2ee0705c43a387295444afcc166e50974ae746588f7fdbe4639198b400de3",
      ),
      Platform.MAC_ARM64 to Triple(
        "llama-b12370-bin-macos-arm64.tar.gz",
        16_914_515L,
        "340369c8495e37342807198a4c6895b3253fea35c52a886ce313eb5b90d72edb",
      ),
      Platform.MAC_X64 to Triple(
        "llama-b12370-bin-macos-x64.tar.gz",
        12_664_824L,
        "5eacc27b7903ee962199f4f8b0140e97583a30b411c8feebeb7c4791789240c8",
      ),
      Platform.WINDOWS_X64 to Triple(
        "llama-b12370-bin-win-vulkan-x64.zip",
        38_113_214L,
        "74e67e5832f4c1e1a0af6a699c1f87ce1079d27e10a49896a617a061b4fb62c1",
      ),
      Platform.WINDOWS_ARM64 to Triple(
        "llama-b12370-bin-win-vulkan-arm64.zip",
        26_041_196L,
        "df28c56e1cd67dd8d8d3d8e8ff176b873049b08e54bf96d7fa00bf5dfbf76a4a",
      ),
    )
    assertEquals("b12370", ServerBuild.RELEASE)
    for (platform in Platform.entries) {
      val build = ServerBuild.of(platform)
      val (file, size, sha) = expected.getValue(platform)
      assertSame(platform, build.platform)
      assertArtifact(build.artifact, base + file, file, size, sha)
      val windows = file.endsWith(".zip")
      assertSame(
        if (windows) ArchiveKind.ZIP else ArchiveKind.TAR_GZ,
        build.kind,
      )
      assertEquals(
        if (windows) "llama-server.exe" else "llama-b12370/llama-server",
        build.executable,
      )
    }
  }

  @Test
  fun serverCommandLine() {
    val install = Installation(Path.of("/opt/ls"), Path.of("/m/q.gguf"))
    val common = listOf(
      install.executable.toString(), "-m", install.model.toString(),
      "--host", "127.0.0.1", "--port", "4242", "-c", "32768", "-np", "1",
    )
    val tail = listOf(
      "-b", "1024", "-ub", "1024", "--cache-reuse", "256",
      "--no-slots", "--no-webui", "--cors-origins", "localhost",
    )
    assertEquals(
      common + listOf("-ngl", "999") + tail,
      ServerCommand.argv(install, 4242, true, 32_768),
    )
    assertEquals(
      common + listOf("-ngl", "0") + tail,
      ServerCommand.argv(install, 4242, false, 32_768),
    )
  }

  @Test
  fun serverEnvironmentDropsLlamaVariablesAndAddsTheKey() {
    val inherited = mapOf(
      "PATH" to "/bin",
      "GGML_VK_VISIBLE_DEVICES" to "0",
      "LLAMA_ARG_HOST" to "0.0.0.0",
      "Llama_Arg_Tools" to "all",
      "LLAMA_API_KEY" to "theirs",
      "MY_LLAMA_" to "kept",
    )
    assertEquals(
      mapOf(
        "PATH" to "/bin",
        "GGML_VK_VISIBLE_DEVICES" to "0",
        "MY_LLAMA_" to "kept",
        "LLAMA_API_KEY" to "k",
      ),
      ServerCommand.environment(inherited, "k"),
    )
    assertEquals("LLAMA_API_KEY", ServerCommand.API_KEY_ENV)
  }
}
