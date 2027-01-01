package com.luma.remote.protocol

import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test

class RemoteSocketPolicyTest {
    @Test fun handshakeIsBoundedAndReadyConnectionUsesHeartbeatTimeout() {
        ServerSocket(0).use { server ->
            Socket("127.0.0.1", server.localPort).use { client ->
                server.accept().use { peer ->
                    RemoteSocketPolicy.handshake(client)
                    assertEquals(RemoteSocketPolicy.HANDSHAKE_TIMEOUT_MS, client.soTimeout)

                    // The pairing/handshake phase must not leave the socket unbounded.
                    client.soTimeout = 40
                    try {
                        Wire.frame(client.getInputStream())
                        fail("Expected the handshake idle timeout")
                    } catch (_: SocketTimeoutException) {
                        // Expected.
                    }

                    RemoteSocketPolicy.ready(client)
                    assertEquals(RemoteSocketPolicy.READY_READ_TIMEOUT_MS, client.soTimeout)
                    assertTrue(client.keepAlive)

                    val executor = Executors.newSingleThreadExecutor()
                    try {
                        val read = executor.submit<ByteArray> {
                            Wire.frame(client.getInputStream())
                        }
                        Thread.sleep(100)
                        assertFalse("A normal idle period must not finish a frame read", read.isDone)
                        Wire.write(peer.getOutputStream(), byteArrayOf(8, 1))
                        assertArrayEquals(byteArrayOf(8, 1), read.get(2, TimeUnit.SECONDS))

                        // A connection that stops receiving TV pings must become detectable.
                        client.soTimeout = 40
                        try {
                            Wire.frame(client.getInputStream())
                            fail("Expected a quiet ready connection to time out")
                        } catch (_: SocketTimeoutException) {
                            // Expected; production uses the longer 16-second timeout.
                        }
                    } finally {
                        executor.shutdownNow()
                    }
                }
            }
        }
    }
}
