package com.asgerjon.comp1337

/**
 * An expected, user-fixable failure: bad settings or a misbehaving model
 * server. These are reported to the user as a notification. Anything else
 * thrown inside the plugin is a bug and goes to the IDE error reporter.
 */
class Comp1337Exception(
  val reason: String,
  cause: Throwable?,
) : RuntimeException(reason, cause) {
  constructor(reason: String) : this(reason, null)
}
