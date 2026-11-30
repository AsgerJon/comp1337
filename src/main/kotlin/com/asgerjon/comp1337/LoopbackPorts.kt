package com.asgerjon.comp1337

import java.net.InetAddress
import java.net.ServerSocket

/**
 * Picks a free loopback port by binding port 0 and releasing it. The
 * server gets the port a moment later; a clash fails its startup loudly.
 */
object LoopbackPorts : PortSource {
  override fun next(): Int =
    ServerSocket(0, 0, InetAddress.getLoopbackAddress()).use {
      it.localPort
    }
}
