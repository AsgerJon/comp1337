package com.asgerjon.comp1337

/** What the settings page says under "Paused". */
object PauseNote {
  /**
   * The note for [mode], where managed mode would run [model], whose
   * download is in [state].
   */
  fun of(
    mode: ServerMode,
    model: ManagedModel,
    state: DownloadState,
  ): String {
    if (mode != ServerMode.MANAGED) {
      return "Nothing is sent to your server until you resume."
    }
    val name = model.title
    return when (state) {
      DownloadState.INSTALLED ->
        "Nothing is running and no memory is in use. $name is " +
          "downloaded and starts when you resume."
      DownloadState.DOWNLOADING ->
        "Nothing is running. $name is still downloading; it starts " +
          "once it is here and you have resumed."
      DownloadState.MISSING ->
        "Nothing is running. $name is not downloaded yet; it has to " +
          "be before it can start."
    }
  }
}
