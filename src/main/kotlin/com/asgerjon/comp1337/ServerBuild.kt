package com.asgerjon.comp1337

/**
 * The pinned llama.cpp release build for one [platform]: its archive,
 * container format, and the server binary's path inside the archive.
 */
class ServerBuild(
  val platform: Platform,
  val artifact: Artifact,
  val kind: ArchiveKind,
  val executable: String,
) {
  companion object {
    /** llama.cpp release tag every build below comes from. */
    const val RELEASE: String = "b12370"

    private const val BASE =
      "https://github.com/ggml-org/llama.cpp/releases/download/$RELEASE/"

    /**
     * The build for [platform]. Vulkan builds load their GPU backend
     * dynamically and fall back to the bundled CPU backends when no
     * Vulkan device is present.
     */
    fun of(platform: Platform): ServerBuild = when (platform) {
      Platform.LINUX_X64 -> unix(
        platform,
        "ubuntu-vulkan-x64",
        36_185_398,
        "f30b2f53d7bf21a1ed9bdd92c085b1108223110981a5cc89f46f09e8ad94dea6",
      )
      Platform.LINUX_ARM64 -> unix(
        platform,
        "ubuntu-vulkan-arm64",
        29_459_747,
        "c5d2ee0705c43a387295444afcc166e50974ae746588f7fdbe4639198b400de3",
      )
      Platform.MAC_ARM64 -> unix(
        platform,
        "macos-arm64",
        16_914_515,
        "340369c8495e37342807198a4c6895b3253fea35c52a886ce313eb5b90d72edb",
      )
      Platform.MAC_X64 -> unix(
        platform,
        "macos-x64",
        12_664_824,
        "5eacc27b7903ee962199f4f8b0140e97583a30b411c8feebeb7c4791789240c8",
      )
      Platform.WINDOWS_X64 -> windows(
        platform,
        "win-vulkan-x64",
        38_113_214,
        "74e67e5832f4c1e1a0af6a699c1f87ce1079d27e10a49896a617a061b4fb62c1",
      )
      Platform.WINDOWS_ARM64 -> windows(
        platform,
        "win-vulkan-arm64",
        26_041_196,
        "df28c56e1cd67dd8d8d3d8e8ff176b873049b08e54bf96d7fa00bf5dfbf76a4a",
      )
    }

    private fun unix(
      platform: Platform,
      variant: String,
      size: Long,
      sha256: String,
    ): ServerBuild {
      val name = "llama-$RELEASE-bin-$variant.tar.gz"
      return ServerBuild(
        platform,
        Artifact(BASE + name, name, size, sha256),
        ArchiveKind.TAR_GZ,
        "llama-$RELEASE/llama-server",
      )
    }

    private fun windows(
      platform: Platform,
      variant: String,
      size: Long,
      sha256: String,
    ): ServerBuild {
      val name = "llama-$RELEASE-bin-$variant.zip"
      return ServerBuild(
        platform,
        Artifact(BASE + name, name, size, sha256),
        ArchiveKind.ZIP,
        "llama-server.exe",
      )
    }
  }
}
