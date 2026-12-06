package com.asgerjon.comp1337

/**
 * An expected, user-fixable failure: bad settings or a misbehaving model
 * server. These are reported to the user as a notification, offering
 * [fix] when there is one. Anything else thrown inside the plugin is a
 * bug and goes to the IDE error reporter.
 */
open class Comp1337Exception(
  val reason: String,
  cause: Throwable?,
  val fix: Fix?,
) : RuntimeException(reason, cause) {
  constructor(reason: String) : this(reason, null, null)

  constructor(reason: String, cause: Throwable?) : this(reason, cause, null)
}
