package com.orbit.app

import org.junit.Assert.*
import org.junit.Test

class PairingInfoTest {
    private val fp = "ab".repeat(32)
    private val code = "Qm9ndXNDb2RlRm9yVGVzdA"
    private val text = "orbit://pair?v=1&h=192.168.0.10,10.0.0.2&p=47821&u=47822&fp=$fp&c=$code&id=abc&n=My%20PC"

    @Test fun readsTheQrText() {
        val info = PairingInfo.parse(text)!!
        assertEquals(listOf("192.168.0.10", "10.0.0.2"), info.hosts)
        assertEquals("My PC", info.pcName)
        assertEquals(code, info.code)
    }

    @Test fun refusesOtherText() {
        assertNull(PairingInfo.parse("https://example.com"))
        assertNull(PairingInfo.parse(text.replace("v=1", "v=9")))
        assertNull(PairingInfo.parse(text.replace(fp, "abc")))
    }

    @Test fun codesAndKeysNeverShow() {
        assertFalse(PairingInfo.parse(text).toString().contains(code))
        assertFalse(AppLog.redact("x $text y").contains(code))
        assertFalse(AppLog.redact("key $code").contains(code))
        assertFalse(Paired("i", "n", fp, 1, 2, "d", code, "h").toString().contains(code))
    }
}
