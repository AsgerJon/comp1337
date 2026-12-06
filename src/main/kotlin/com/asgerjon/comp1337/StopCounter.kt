package com.asgerjon.comp1337

/**
 * How many times the model server was stopped on purpose so far. A
 * request that fails compares the count from before with the one
 * after: if it moved, the failure is that stop's doing, not a problem.
 */
fun interface StopCounter {
  fun count(): Int
}
