package com.asgerjon.comp1337

/**
 * Managed mode end to end: picks the server build for this machine,
 * checks the installation, and aims requests at the supervisor's
 * server. A missing installation raises with [Fix.INSTALL_MANAGED],
 * which the IDE turns into a download button; nothing is downloaded
 * without it. For [GRACE_MS] after the server became ready, requests
 * get [LENIENCY] times the timeout, while its GPU kernels and prompt
 * cache warm up. [builds] and [models] map to pinned artifacts; the IDE
 * passes [ServerBuild.of] and [ManagedModel.artifact].
 */
class ManagedRuntime(
  private val osName: String,
  private val osArch: String,
  private val builds: (Platform) -> ServerBuild,
  private val models: (ManagedModel) -> Artifact,
  private val installer: Installer,
  private val supervisor: ServerSupervisor,
  private val ticker: Ticker,
) : EndpointResolver {
  override fun resolve(config: CompletionConfig): CompletionConfig {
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
    val access = supervisor.access(
      install,
      config.useGpu,
      config.managedModel.contextTokens,
    )
    val age = ticker.nowMs() - access.readyAtMs
    val timeout = if (age < GRACE_MS) {
      config.timeoutMs * LENIENCY
    } else {
      config.timeoutMs
    }
    return config.withManagedEndpoint(
      access.endpoint,
      access.apiKey,
      timeout,
    )
  }

  /** Megabytes still to download for [config]'s model, rounded up. */
  fun pendingMegabytes(config: CompletionConfig): Long =
    megabytes(installer.pendingBytes(build(), models(config.managedModel)))

  /**
   * Installs what [config] needs, deletes files no current pin uses, and
   * clears any remembered startup failure, so the next request starts
   * the fresh installation. Models of the other current pins are kept,
   * so switching back needs no download.
   */
  fun install(
    config: CompletionConfig,
    progress: InstallProgress,
  ): Installation {
    val build = build()
    val install =
      installer.install(build, models(config.managedModel), progress)
    installer.prune(build, ManagedModel.entries.map(models))
    supervisor.reset()
    return install
  }

  /** Bytes the downloaded server builds and models take. */
  fun downloadedBytes(): Long = installer.downloadedBytes()

  /**
   * Stops the server and deletes every downloaded file, returning the
   * bytes freed. The next request offers the download again.
   */
  fun deleteDownloads(): Long {
    supervisor.stop()
    return installer.deleteAll()
  }

  private fun build(): ServerBuild = builds(Platform.detect(osName, osArch))

  private fun megabytes(bytes: Long): Long = (bytes + MB - 1) / MB

  companion object {
    /** How long after a start requests are given more time. */
    const val GRACE_MS: Long = 60_000

    /** How many times the timeout they are given meanwhile. */
    const val LENIENCY: Int = 3

    private const val MB = 1_000_000L
  }
}
