package com.asgerjon.comp1337

/** Supplies kept suggestions that resemble the code before the caret. */
fun interface StyleSource {
  /** At most [count] examples, most alike first; may be empty. */
  fun examples(before: String, count: Int): List<String>
}
