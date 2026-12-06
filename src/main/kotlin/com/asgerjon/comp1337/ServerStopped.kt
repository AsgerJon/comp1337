package com.asgerjon.comp1337

/**
 * The managed server was stopped on purpose, or is not to be started:
 * the user paused comp1337, or what it runs from is being removed.
 * Whoever did that says so to the user; a request that runs into it
 * has nothing to report and ends quietly.
 */
class ServerStopped(reason: String) : Comp1337Exception(reason)
