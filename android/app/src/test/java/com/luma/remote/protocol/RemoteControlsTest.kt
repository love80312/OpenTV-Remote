package com.luma.remote.protocol

import org.junit.Assert.*
import org.junit.Test

class RemoteControlsTest {
    @Test fun okAndPowerNativeHoldUseOneDownAndReleaseInsteadOfShortPresses() {
        assertEquals(setOf(Command.UP,Command.DOWN,Command.LEFT,Command.RIGHT,Command.OK,Command.POWER),AndroidTvProtocol.heldCommands)
        for(command in listOf(Command.OK,Command.POWER)) {
            val down=Wire.parse(AndroidTvProtocol.key(command,KeyDirection.DOWN)).nested(10)
            val up=Wire.parse(AndroidTvProtocol.key(command,KeyDirection.UP)).nested(10)
            assertEquals(command.androidKey,down.num(1));assertEquals(1,down.num(2))
            assertEquals(command.androidKey,up.num(1));assertEquals(2,up.num(2))
        }
    }
    @Test fun existingNavigationEncodingRemainsCompatible() {
        assertArrayEquals(byteArrayOf(0x52,4,8,23,16,3),AndroidTvProtocol.key(Command.OK))
        assertEquals(4,Wire.parse(AndroidTvProtocol.key(Command.BACK)).nested(10).num(1))
        assertEquals(3,Wire.parse(AndroidTvProtocol.key(Command.HOME)).nested(10).num(1))
    }
    @Test fun keypadSendsAndroidDigitKeysInNumericOrder() {
        assertEquals((7..16).toList(),AndroidTvProtocol.digits.map { Wire.parse(AndroidTvProtocol.key(it)).nested(10).num(1) })
    }
    @Test fun tvAndAppDrawerUseMultibyteAndroidKeyCodes() {
        assertArrayEquals(byteArrayOf(0x52,5,8,0xaa.toByte(),1,16,3),AndroidTvProtocol.key(Command.TV))
        assertEquals(178,Wire.parse(AndroidTvProtocol.key(Command.INPUT)).nested(10).num(1))
        assertEquals(284,Wire.parse(AndroidTvProtocol.key(Command.APPS)).nested(10).num(1))
        assertEquals(166,Wire.parse(AndroidTvProtocol.key(Command.CHANNEL_UP)).nested(10).num(1))
    }
    @Test fun featureNegotiationDoesNotExposeUnsupportedFeatures() {
        val keysOnly=AndroidTvProtocol.capabilities(2)
        assertTrue(keysOnly.commands.containsAll(AndroidTvProtocol.digits))
        assertFalse(Command.POWER in keysOnly.commands);assertFalse(Command.VOLUME_UP in keysOnly.commands)
        assertFalse(keysOnly.apps);assertFalse(keysOnly.text);assertFalse(keysOnly.voice)
        assertTrue(AndroidTvProtocol.capabilities(0).commands.isEmpty())
        val voiceOnly=AndroidTvProtocol.capabilities(2 or 8)
        assertTrue(voiceOnly.voice);assertFalse(Command.POWER in voiceOnly.commands)
        val all=AndroidTvProtocol.capabilities(2 or 4 or 8 or 32 or 64 or 512)
        assertTrue(all.text && all.apps && all.voice);assertTrue(Command.POWER in all.commands && Command.MUTE in all.commands)
    }
    @Test fun voiceUsesSearchBeginPayloadAndEndMessages() {
        val search=Wire.parse(AndroidTvProtocol.voiceSearch()).single()
        assertEquals(10,search.number)
        assertEquals(84,Wire.parse(search.bytes!!).single { it.number==1 }.numberValue.toInt())
        assertEquals(3,Wire.parse(search.bytes!!).single { it.number==2 }.numberValue.toInt())
        val begin=Wire.parse(AndroidTvProtocol.voiceBegin(123)).single()
        assertEquals(30,begin.number);assertEquals(123,Wire.parse(begin.bytes!!).num(1))
        val payload=Wire.parse(AndroidTvProtocol.voicePayload(123,ByteArray(9000){7}).single()).single()
        assertEquals(31,payload.number)
        val body=Wire.parse(payload.bytes!!)
        assertEquals(123,body.num(1));assertEquals(9000,body.single { it.number==2 }.bytes!!.size)
        val end=Wire.parse(AndroidTvProtocol.voiceEnd(123)).single()
        assertEquals(32,end.number);assertEquals(123,Wire.parse(end.bytes!!).num(1))
    }
    @Test fun voicePayloadIsSplitAtTwentyKiBAndSmallTailIsPaddedToEightKiB() {
        val messages=AndroidTvProtocol.voicePayload(7,ByteArray(20*1024+5){1})
        assertEquals(2,messages.size)
        val first=Wire.parse(Wire.parse(messages[0]).single().bytes!!).single { it.number==2 }.bytes!!
        val second=Wire.parse(Wire.parse(messages[1]).single().bytes!!).single { it.number==2 }.bytes!!
        assertEquals(20*1024,first.size)
        assertEquals(8*1024,second.size)
        assertThrows(IllegalArgumentException::class.java) { AndroidTvProtocol.voicePayload(7,byteArrayOf()) }
        assertThrows(IllegalArgumentException::class.java) { AndroidTvProtocol.voiceBegin(0) }
    }
    @Test fun shortcutUsesRemoteV2Field90AndPreservesUrl() {
        val message=Wire.parse(AndroidTvProtocol.app(AppShortcut.defaults.first()))
        assertEquals(90,message.single().number)
        assertEquals("https://www.youtube.com/",String(message.nested(90).single().bytes!!))
    }
    @Test fun shortcutsRejectExecutableUrlsCredentialsAndMalformedData() {
        listOf("javascript:alert(1)","intent://youtube/#Intent;end","file:///sdcard/a","http://youtube.com","https://user:password@youtube.com","https://youtube.com:8443/","https:///missing","https://you tube.com").forEach {
            val shortcut=AppShortcut("App",it);assertFalse(it,shortcut.isValid());assertThrows(IllegalArgumentException::class.java) { AndroidTvProtocol.app(shortcut) }
        }
        assertFalse(AppShortcut("", "https://youtube.com").isValid())
        assertFalse(AppShortcut("Bad\nname", "https://youtube.com").isValid())
        assertFalse(AppShortcut("x".repeat(25),"https://youtube.com").isValid())
    }
    @Test fun validCustomLinksAndBuiltinsCanBeSent() {
        assertTrue(AppShortcut.defaults.all { it.isValid() })
        assertTrue(AppShortcut("My channel","https://www.youtube.com/watch?v=test").isValid())
    }
}

class TvKeyboardRequestTest {
    @Test fun explicitTvImeRequestCarriesFieldCounterWithoutRetainingTvText() {
        val status=Wire.message(Wire.int(1,42),Wire.string(2,"private TV text"),Wire.int(3,3),Wire.int(4,3))
        val message=Wire.parse(Wire.bytes(22,Wire.bytes(2,status)))
        assertEquals(TvKeyboardRequest(9,42),AndroidTvProtocol.keyboardRequest(message,9))
    }
    @Test fun ordinaryAppOrCounterMessagesDoNotPopUpPhoneKeyboard() {
        assertNull(AndroidTvProtocol.keyboardRequest(Wire.parse(Wire.bytes(20,Wire.int(1,1))),1))
        assertNull(AndroidTvProtocol.keyboardRequest(Wire.parse(Wire.bytes(21,Wire.int(1,4))),2))
        assertNull(AndroidTvProtocol.keyboardRequest(Wire.parse(Wire.bytes(22,byteArrayOf())),3))
    }
    @Test fun noSelectionImeStatusIsIgnoredWithoutDroppingConnection() {
        val negative=ByteArray(10) { if(it==9)1 else 0xff.toByte() }
        val status=Wire.message(Wire.int(1,4),Wire.varint(24)+negative,Wire.varint(32)+negative)
        val message=Wire.parse(Wire.bytes(22,Wire.bytes(2,status)))
        assertNull(AndroidTvProtocol.keyboardRequest(message,1))
    }
    @Test fun selectableShortcutIconDoesNotChangeAppLinkTransport() {
        val shortcut=AppShortcut("Music","https://music.youtube.com/",ShortcutIcon.MUSIC)
        assertTrue(shortcut.isValid())
        assertEquals(shortcut.url,String(Wire.parse(AndroidTvProtocol.app(shortcut)).nested(90).single().bytes!!))
    }
}
