package com.asgerjon.comp1337

/** Default settings with [block] applied. */
fun settings(
  block: Comp1337Settings.State.() -> Unit,
): Comp1337Settings.State = Comp1337Settings.State().apply(block)

/** A validated config from default settings with [block] applied. */
fun config(block: Comp1337Settings.State.() -> Unit): CompletionConfig =
  CompletionConfig.from(settings(block))

/** A validated config from default settings. */
fun defaultConfig(): CompletionConfig = config {}
