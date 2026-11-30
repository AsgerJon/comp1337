package com.asgerjon.comp1337

/**
 * What the model wrote, and whether it stopped because it ran out of
 * tokens rather than because it was done.
 */
class Completion(val text: String, val truncated: Boolean)
