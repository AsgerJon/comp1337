package com.asgerjon.comp1337

import kotlin.test.Test
import kotlin.test.assertEquals

class PauseNoteTest {
  private fun managed(state: DownloadState): String =
    PauseNote.of(ServerMode.MANAGED, ManagedModel.QWEN_7B, state)

  @Test
  fun aDownloadedModelIsReadyToStart() {
    assertEquals(
      "Nothing is running and no memory is in use. Qwen2.5-Coder 7B " +
        "is downloaded and starts when you resume.",
      managed(DownloadState.INSTALLED),
    )
  }

  @Test
  fun aDownloadInProgressIsMentioned() {
    assertEquals(
      "Nothing is running. Qwen2.5-Coder 7B is still downloading; it " +
        "starts once it is here and you have resumed.",
      managed(DownloadState.DOWNLOADING),
    )
  }

  @Test
  fun aMissingModelIsMentioned() {
    assertEquals(
      "Nothing is running. Qwen2.5-Coder 7B is not downloaded yet; it " +
        "has to be before it can start.",
      managed(DownloadState.MISSING),
    )
  }

  @Test
  fun externalModeHasNoModelToTalkAbout() {
    for (state in DownloadState.entries) {
      assertEquals(
        "Nothing is sent to your server until you resume.",
        PauseNote.of(ServerMode.EXTERNAL, ManagedModel.QWEN_0_5B, state),
      )
    }
  }

  @Test
  fun downloadStatesHaveTheirWords() {
    assertEquals(
      listOf("Not downloaded", "Downloading", "Downloaded"),
      DownloadState.entries.map { it.shown },
    )
  }
}
