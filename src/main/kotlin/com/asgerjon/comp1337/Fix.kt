package com.asgerjon.comp1337

/** A one-click remedy the IDE can offer next to a problem notice. */
enum class Fix {
  /** Download llama-server and the selected model for managed mode. */
  INSTALL_MANAGED,

  /** Delete the training data file, which could not be read. */
  DELETE_FEEDBACK,
}
