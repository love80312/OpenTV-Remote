package com.luma.remote.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PowerPressProtocolTest {
    @Test fun powerIsEligibleForNativePressAndHold() {
        assertTrue(Command.POWER in AndroidTvProtocol.heldCommands)
        assertTrue(Command.POWER in pressCommands)
    }

    @Test fun powerTapUsesShortAndLongPressUsesDownThenUp() {
        val tap=Wire.parse(AndroidTvProtocol.key(Command.POWER)).nested(10)
        val down=Wire.parse(AndroidTvProtocol.key(Command.POWER,KeyDirection.DOWN)).nested(10)
        val up=Wire.parse(AndroidTvProtocol.key(Command.POWER,KeyDirection.UP)).nested(10)

        assertEquals(26,tap.num(1))
        assertEquals(KeyDirection.SHORT.wire,tap.num(2))
        assertEquals(26,down.num(1))
        assertEquals(KeyDirection.DOWN.wire,down.num(2))
        assertEquals(26,up.num(1))
        assertEquals(KeyDirection.UP.wire,up.num(2))
    }

    @Test fun okAndPowerRemainTapOrHoldKeys() {
        assertTrue(Command.OK in pressCommands)
        assertTrue(Command.POWER in pressCommands)
    }

    @Test fun voiceProtocolUsesSearchBeginPayloadAndEndFields() {
        val search=Wire.parse(AndroidTvProtocol.voiceSearch())
        assertEquals(10,search.single().number)
        assertEquals(84,search.nested(10).num(1))
        assertEquals(KeyDirection.SHORT.wire,search.nested(10).num(2))

        val begin=Wire.parse(AndroidTvProtocol.voiceBegin(73))
        assertEquals(30,begin.single().number)
        assertEquals(73,begin.nested(30).num(1))
        assertEquals(8_000,begin.nested(30).num(10))
        assertEquals(16,begin.nested(30).num(11))
        assertEquals(2,begin.nested(30).num(12))

        val pcm=ByteArray(AndroidTvProtocol.VOICE_CHUNK_BYTES)
        val payload=Wire.parse(AndroidTvProtocol.voicePayload(pcm))
        assertEquals(31,payload.single().number)
        assertEquals(AndroidTvProtocol.VOICE_CHUNK_BYTES,payload.single().bytes!!.size)
        assertTrue(payload.single().bytes!!.contentEquals(pcm))

        val end=Wire.parse(AndroidTvProtocol.voiceEnd(73))
        assertEquals(32,end.single().number)
        assertEquals(73,end.nested(32).num(1))
    }

    @Test fun voiceCapabilityRequiresNegotiatedFeatureBit() {
        assertTrue(AndroidTvProtocol.capabilities(2 or 8).voice)
        assertTrue(!AndroidTvProtocol.capabilities(2).voice)
    }
}
