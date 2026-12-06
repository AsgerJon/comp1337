package com.asgerjon.comp1337

import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.listDirectoryEntries

/**
 * Owns the managed-mode files under [root]. Server builds and models are
 * stored under content-addressed names (a prefix of their SHA-256), so a
 * changed pin can never be mistaken for an installed older file.
 * Installing, pruning and deleting take turns, so neither cleanup can
 * remove a download in progress.
 */
class Installer(private val root: Path, private val downloader: Downloader) {
  /** The folders that hold downloads, as opposed to history and log. */
  private val downloaded = listOf(LLAMA, MODELS, DOWNLOADS)

  /** Where the server log goes. */
  val logFile: Path = root.resolve("logs").resolve("llama-server.log")

  /** Where [build] is, or will be, unpacked. */
  fun serverDir(build: ServerBuild): Path =
    root.resolve(LLAMA)
      .resolve("${ServerBuild.RELEASE}-${build.artifact.sha256.take(12)}")

  /** Where [model] is, or will be, stored. */
  fun modelFile(model: Artifact): Path =
    root.resolve(MODELS)
      .resolve("${model.sha256.take(12)}-${model.fileName}")

  /** Whether [build]'s server binary is in place. */
  fun hasServer(build: ServerBuild): Boolean =
    Files.isRegularFile(executable(build))

  /** Whether [model]'s file is in place. */
  fun hasModel(model: Artifact): Boolean =
    Files.isRegularFile(modelFile(model))

  /** The installation for [build] and [model], or null if incomplete. */
  fun installed(build: ServerBuild, model: Artifact): Installation? {
    if (!hasServer(build)) return null
    if (!hasModel(model)) return null
    return Installation(executable(build), modelFile(model))
  }

  /** Bytes still to download before [build] and [model] are installed. */
  fun pendingBytes(build: ServerBuild, model: Artifact): Long {
    var bytes = 0L
    if (!hasServer(build)) bytes += build.artifact.size
    if (!hasModel(model)) bytes += model.size
    return bytes
  }

  /**
   * Downloads and unpacks whatever is missing. [progress] receives the
   * bytes done and the total for this call; it may throw to cancel.
   */
  @Synchronized
  fun install(
    build: ServerBuild,
    model: Artifact,
    progress: InstallProgress,
  ): Installation {
    val total = pendingBytes(build, model)
    var done = 0L
    val executable = executable(build)
    if (!hasServer(build)) {
      val archive =
        root.resolve(DOWNLOADS).resolve(build.artifact.fileName)
      downloader.download(build.artifact, archive) {
        progress.update(done + it, total)
      }
      done += build.artifact.size
      Archives.unpack(archive, build.kind, serverDir(build))
      Files.delete(archive)
      if (!hasServer(build)) {
        throw Comp1337Exception(
          "${build.artifact.fileName} has no ${build.executable}"
        )
      }
    }
    val gguf = modelFile(model)
    if (!hasModel(model)) {
      downloader.download(model, gguf) {
        progress.update(done + it, total)
      }
    }
    return Installation(executable, gguf)
  }

  /**
   * Deletes every server build but [build]'s and every model file but
   * those of [models], and whatever cancelled downloads left behind, so
   * the files of older pins do not pile up.
   */
  @Synchronized
  fun prune(build: ServerBuild, models: List<Artifact>) {
    deleteAllBut(LLAMA, setOf(serverDir(build).fileName.toString()))
    val kept = models.map { modelFile(it).fileName.toString() }
    deleteAllBut(MODELS, kept.toSet())
    deleteAllBut(DOWNLOADS, setOf())
  }

  /** Bytes taken by downloaded server builds and models. */
  fun downloadedBytes(): Long = downloaded.sumOf { bytes(root.resolve(it)) }

  /**
   * Deletes all downloaded server builds and models (not the history or
   * the log) and returns the bytes freed. The server must be stopped:
   * a running executable cannot be deleted on Windows.
   */
  @Synchronized
  fun deleteAll(): Long {
    var freed = 0L
    for (name in downloaded) {
      val dir = root.resolve(name)
      freed += bytes(dir)
      delete(dir)
    }
    return freed
  }

  /**
   * Deletes [model]'s file and returns the bytes freed, 0 if it was not
   * there. A server running that model must be stopped first, as for
   * [deleteAll].
   */
  @Synchronized
  fun deleteModel(model: Artifact): Long {
    val file = modelFile(model)
    val freed = bytes(file)
    delete(file)
    return freed
  }

  private fun deleteAllBut(name: String, keep: Set<String>) {
    val dir = root.resolve(name)
    if (!Files.isDirectory(dir)) return
    for (entry in dir.listDirectoryEntries()) {
      if (entry.fileName.toString() !in keep) delete(entry)
    }
  }

  private fun delete(path: Path) {
    try {
      Archives.deleteTree(path)
    } catch (e: IOException) {
      throw Comp1337Exception("Cannot delete $path: $e", e)
    }
  }

  private fun bytes(path: Path): Long =
    path.toFile().walk().filter { it.isFile }.sumOf { it.length() }

  private fun executable(build: ServerBuild): Path =
    serverDir(build).resolve(build.executable)

  private companion object {
    const val LLAMA = "llama"
    const val MODELS = "models"
    const val DOWNLOADS = "downloads"
  }
}
