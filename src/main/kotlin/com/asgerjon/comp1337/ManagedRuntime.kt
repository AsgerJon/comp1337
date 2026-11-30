package com.asgerjon.comp1337

/**
 * Managed mode end to end: picks the server build for this machine,
 * checks the installation, and hands out the supervisor's endpoint. A
 * missing installation raises with [Fix.INSTALL_MANAGED], which the IDE
 * turns into a download button; nothing is downloaded without it.
 * [builds] and [models] map to pinned artifacts; the IDE passes
 * [ServerBuild.of] and [ManagedModel.artifact].
 */
class ManagedRuntime(
  private val osName: String,
  private val osArch: String,
  private val builds: (Platform) -> ServerBuild,
  private val models: (ManagedModel) -> Artifact,
  private val installer: Installer,
  private val supervisor: ServerSupervisor,
) : EndpointResolver {
  override fun endpoint(config: CompletionConfig): String {
    val build = build()
    val model = models(config.managedModel)
    val install = installer.installed(build, model)
    if (install == null) {
      val pending = megabytes(installer.pendingBytes(build, model))
      throw Comp1337Exception(
        "Managed mode needs llama-server and " +
          "${config.managedModel.label}: $pending MB to download from " +
          "github.com and huggingface.co",
        null,
        Fix.INSTALL_MANAGED,
      )
    }
    return supervisor.endpoint(install, config.useGpu)
  }

  /** Megabytes still to download for [config]'s model, rounded up. */
  fun pendingMegabytes(config: CompletionConfig): Long =
    megabytes(installer.pendingBytes(build(), models(config.managedModel)))

  /**
   * Installs what [config] needs and clears any remembered startup
   * failure, so the next request starts the fresh installation.
   */
  fun install(
    config: CompletionConfig,
    progress: InstallProgress,
  ): Installation {
    val model = models(config.managedModel)
    val install = installer.install(build(), model, progress)
    supervisor.reset()
    return install
  }

  private fun build(): ServerBuild = builds(Platform.detect(osName, osArch))

  private fun megabytes(bytes: Long): Long = (bytes + MB - 1) / MB

  private companion object {
    const val MB = 1_000_000L
  }
}
