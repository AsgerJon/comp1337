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
  @Volatile
  private var active: ActiveDownload? = null

  override fun resolve(config: CompletionConfig): CompletionConfig {
    val build = build()
    val model = models(config.managedModel)
    // Before the files are looked at: if they are deleted from here
    // on, the count moves and no server is started from them.
    val stops = supervisor.stops()
    val install = installer.installed(build, model)
    if (install == null) {
      val pending = ByteSize.text(installer.pendingBytes(build, model))
      throw Comp1337Exception(
        "Managed mode needs llama-server and " +
          "${config.managedModel.title}: $pending to download from " +
          "github.com and huggingface.co",
        null,
        Fix.INSTALL_MANAGED,
      )
    }
    val access = supervisor.access(
      install,
      config.useGpu,
      config.managedModel.contextTokens,
      stops,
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

  /** Bytes still to download before [model] can run. */
  fun pendingBytes(model: ManagedModel): Long =
    installer.pendingBytes(build(), models(model))

  /**
   * Installs llama-server and [model], deletes files no current pin
   * uses, and clears any remembered startup failure, so the next request
   * starts the fresh installation. Models of the other current pins are
   * kept, so switching back needs no download. One install runs at a
   * time; [status] and [downloading] follow it.
   */
  @Synchronized
  fun install(
    model: ManagedModel,
    progress: InstallProgress,
  ): Installation {
    val build = build()
    val artifact = models(model)
    val pending = installer.pendingBytes(build, artifact)
    active = ActiveDownload(model, 0, pending)
    try {
      val install = installer.install(build, artifact) { done, total ->
        active = ActiveDownload(model, done, total)
        progress.update(done, total)
      }
      installer.prune(build, ManagedModel.entries.map(models))
      supervisor.reset()
      return install
    } finally {
      active = null
    }
  }

  /** The model whose install is running, or null if none is. */
  fun downloading(): ManagedModel? = active?.model

  /** Whether [model] is here, where it is kept, and how far along. */
  fun status(model: ManagedModel): DownloadStatus {
    val artifact = models(model)
    val path = installer.modelFile(artifact)
    val now = active
    if (now != null && now.model == model) {
      return DownloadStatus(
        DownloadState.DOWNLOADING,
        path,
        now.done,
        now.total,
      )
    }
    val size = artifact.size
    if (installer.hasModel(artifact)) {
      return DownloadStatus(DownloadState.INSTALLED, path, size, size)
    }
    return DownloadStatus(DownloadState.MISSING, path, 0, size)
  }

  /** Whether llama-server for this machine is here, and where. */
  fun server(): DownloadStatus {
    val build = build()
    val path = installer.serverDir(build)
    val size = build.artifact.size
    if (installer.hasServer(build)) {
      return DownloadStatus(DownloadState.INSTALLED, path, size, size)
    }
    return DownloadStatus(DownloadState.MISSING, path, 0, size)
  }

  /**
   * Deletes [model]'s file, first stopping the server if it runs that
   * model, and returns the bytes freed.
   */
  fun remove(model: ManagedModel): Long {
    val artifact = models(model)
    return supervisor.whileNotServing(installer.modelFile(artifact)) {
      installer.deleteModel(artifact)
    }
  }

  /** Bytes the downloaded server builds and models take. */
  fun downloadedBytes(): Long = installer.downloadedBytes()

  /**
   * Stops the server and deletes every downloaded file, returning the
   * bytes freed. The next request offers the download again.
   */
  fun deleteDownloads(): Long =
    supervisor.whileStopped { installer.deleteAll() }

  private fun build(): ServerBuild = builds(Platform.detect(osName, osArch))

  companion object {
    /** How long after a start requests are given more time. */
    const val GRACE_MS: Long = 60_000

    /** How many times the timeout they are given meanwhile. */
    const val LENIENCY: Int = 3
  }
}
