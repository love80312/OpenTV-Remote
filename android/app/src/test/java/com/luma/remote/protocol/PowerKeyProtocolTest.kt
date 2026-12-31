package com.luma.remote.protocol

import org.junit.Assert.assertEquals
import org.junit.Test

class PowerKeyProtocolTest {
    @Test
    fun powerShortPressUsesShortDirection() {
        val key = Wire.parse(AndroidTvProtocol.key(Command.POWER, KeyDirection.SHORT))
        assertEquals(10, key.single().number)
        val payload = Wire.parse(key.single().bytes!!)
        assertEquals(26, payload.num(1))
        assertEquals(KeyDirection.SHORT.wire, payload.num(2))
    }

    @Test
    fun powerLongPressUsesDownThenUpDirections() {
        val down = Wire.parse(AndroidTvProtocol.key(Command.POWER, KeyDirection.DOWN))
        val up = Wire.parse(AndroidTvProtocol.key(Command.POWER, KeyDirection.UP))

        assertEquals(26, Wire.parse(down.single().bytes!!).num(1))
        assertEquals(KeyDirection.DOWN.wire, Wire.parse(down.single().bytes!!).num(2))
        assertEquals(26, Wire.parse(up.single().bytes!!).num(1))
        assertEquals(KeyDirection.UP.wire, Wire.parse(up.single().bytes!!).num(2))
    }
}
