package com.asgerjon.comp1337

/** How alike two texts are, from 0 (nothing shared) to 1 (equal). */
object Likeness {
  /**
   * Twice the longest common subsequence over the combined length, the
   * same scale as Python's difflib ratio. Two empty texts are equal.
   */
  fun ratio(a: String, b: String): Double {
    val total = a.length + b.length
    if (total == 0) return 1.0
    return 2.0 * commonLength(a, b) / total
  }

  private fun commonLength(a: String, b: String): Int {
    var previous = IntArray(b.length + 1)
    var row = IntArray(b.length + 1)
    for (i in a.indices) {
      for (j in b.indices) {
        row[j + 1] = if (a[i] == b[j]) {
          previous[j] + 1
        } else {
          maxOf(previous[j + 1], row[j])
        }
      }
      val swap = previous
      previous = row
      row = swap
    }
    return previous[b.length]
  }
}
