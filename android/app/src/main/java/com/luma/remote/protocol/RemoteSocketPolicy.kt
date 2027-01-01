package com.luma.remote.protocol

import java.net.Socket

internal object RemoteSocketPolicy {
    const val HANDSHAKE_TIMEOUT_MS = 10_000

    // Android TV Remote v2 sends an active-session ping about every five seconds.
    // A 16-second read timeout detects a dead/stalled peer without treating normal
    // idle use as a disconnect. Every received frame naturally resets SO_TIMEOUT.
    const val READY_READ_TIMEOUT_MS = 16_000

    fun handshake(socket: Socket) {
        socket.soTimeout = HANDSHAKE_TIMEOUT_MS
    }

    fun ready(socket: Socket) {
        socket.soTimeout = READY_READ_TIMEOUT_MS
        socket.keepAlive = true
    }
}
