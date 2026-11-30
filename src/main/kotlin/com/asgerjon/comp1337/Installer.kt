package com.asgerjon.comp1337

import java.nio.file.Files
import java.nio.file.Path

/**
 * Owns the managed-mode files under [root]. Server builds and models are
 * stored under content-addressed names (a prefix of their SHA-256), so a
 * changed pin can never be mistaken for an installed older file.
 */
class Installer(private val root: Path, private val downloader: Downloader) {
  /** Where the server log goes. */
  val logFile: Path = root.resolve("logs").resolve("llama-server.log")

  /** The installation for [build] and [model], or null if incomplete. */
  fun installed(build: ServerBuild, model: Artifact): Installation? {
    val executable = executable(build)
    val gguf = modelFile(model)
    if (!Files.isRegularFile(executable)) return null
    if (!Files.isRegularFile(gguf)) return null
    return Installation(executable, gguf)
  }

  /** Bytes still to download before [build] and [model] are installed. */
  fun pendingBytes(build: ServerBuild, model: Artifact): Long {
    var bytes = 0L
    if (!Files.isRegularFile(executable(build))) {
      bytes += build.artifact.size
    }
    if (!Files.isRegularFile(modelFile(model))) {
      bytes += model.size
    }
    return bytes
  }

  /**
   * Downloads and unpacks whatever is missing. [progress] receives the
   * bytes done and the total for this call; it may throw to cancel.
   */
  fun install(
    build: ServerBuild,
    model: Artifact,
    progress: InstallProgress,
  ): Installation {
    val total = pendingBytes(build, model)
    var done = 0L
    val executable = executable(build)
    if (!Files.isRegularFile(executable)) {
      val archive =
        root.resolve("downloads").resolve(build.artifact.fileName)
      downloader.download(build.artifact, archive) {
        progress.update(done + it, total)
      }
      done += build.artifact.size
      Archives.unpack(archive, build.kind, serverDir(build))
      Files.delete(archive)
      if (!Files.isRegularFile(executable)) {
        throw Comp1337Exception(
          "${build.artifact.fileName} has no ${build.executable}"
        )
      }
    }
    val gguf = modelFile(model)
    if (!Files.isRegularFile(gguf)) {
      downloader.download(model, gguf) {
        progress.update(done + it, total)
      }
    }
    return Installation(executable, gguf)
  }

  private fun serverDir(build: ServerBuild): Path =
    root.resolve("llama")
      .resolve("${ServerBuild.RELEASE}-${build.artifact.sha256.take(12)}")

  private fun executable(build: ServerBuild): Path =
    serverDir(build).resolve(build.executable)

  private fun modelFile(model: Artifact): Path =
    root.resolve("models")
      .resolve("${model.sha256.take(12)}-${model.fileName}")
}
