package com.asgerjon.comp1337

/** An OS and CPU pair with a pinned llama-server build. */
enum class Platform(val label: String) {
  LINUX_X64("Linux x64"),
  LINUX_ARM64("Linux arm64"),
  MAC_ARM64("macOS Apple silicon"),
  MAC_X64("macOS Intel"),
  WINDOWS_X64("Windows x64"),
  WINDOWS_ARM64("Windows arm64");

  companion object {
    /**
     * Maps the JVM's `os.name` and `os.arch` to a platform, raising for
     * combinations without a llama-server build.
     */
    fun detect(osName: String, osArch: String): Platform {
      val arm = either(osArch, "aarch64", "arm64")
      if (!arm && !either(osArch, "amd64", "x86_64")) {
        throw unsupported(osName, osArch)
      }
      if (osName.startsWith("linux", ignoreCase = true)) {
        return if (arm) LINUX_ARM64 else LINUX_X64
      }
      if (osName.startsWith("mac", ignoreCase = true)) {
        return if (arm) MAC_ARM64 else MAC_X64
      }
      if (osName.startsWith("windows", ignoreCase = true)) {
        return if (arm) WINDOWS_ARM64 else WINDOWS_X64
      }
      throw unsupported(osName, osArch)
    }

    private fun either(value: String, a: String, b: String): Boolean =
      a.equals(value, ignoreCase = true) ||
        b.equals(value, ignoreCase = true)

    private fun unsupported(osName: String, osArch: String) =
      Comp1337Exception(
        "Managed mode has no llama-server build for $osName/$osArch; " +
          "switch to external mode and run your own server"
      )
  }
}
