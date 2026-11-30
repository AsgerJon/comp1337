package com.asgerjon.comp1337

/**
 * A message for the user: a new problem, or recovery from one, with the
 * [fix] the IDE should offer, if any.
 */
class Notice(val message: String, val isProblem: Boolean, val fix: Fix?)
