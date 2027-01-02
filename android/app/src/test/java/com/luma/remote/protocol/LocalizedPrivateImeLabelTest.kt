package com.luma.remote.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LocalizedPrivateImeLabelTest {
    @Test fun localizedPasswordAndPinLabelsNeverExposeTvFieldContents() {
        val labels = listOf(
            "Password",
            "密碼",
            "密码",
            "パスワード",
            "비밀번호",
            "PIN",
            "PIN碼",
            "PIN码",
            "Пароль",
            "գաղտնաբառ"
        )

        labels.forEach { label ->
            val status = Wire.message(
                Wire.int(1, 1),
                Wire.string(2, "sensitive value"),
                Wire.int(3, 15),
                Wire.int(4, 15),
                Wire.string(6, label)
            )
            val message = Wire.parse(Wire.bytes(22, Wire.bytes(2, status)))
            val session = AndroidImeSession()

            session.receive(message)

            assertEquals("Label '$label' must remain private", TvImeMode.PRIVATE, session.snapshot.mode)
            assertNull("Label '$label' must not expose field text", session.snapshot.value)
            assertNull("Label '$label' must not enable live edits", session.nextEdit())
        }
    }
}
