package com.dreammryang.androidutils.flyadb.core.data

import com.dreammryang.androidutils.flyadb.core.model.AdbDevice
import com.dreammryang.androidutils.flyadb.core.model.ConnectionState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecentDeviceCodecTest {
    @Test
    fun decodesLegacyFourFieldFormat() {
        val decoded = RecentDeviceCodec.decode("192.168.1.88:5555|Android TV|192.168.1.88|5555")
        assertNotNull(decoded)
        requireNotNull(decoded)
        assertEquals("192.168.1.88:5555", decoded.id)
        assertEquals("Android TV", decoded.name)
        assertEquals("", decoded.alias)
        assertEquals("Android TV", decoded.displayName)
        assertFalse(decoded.pinned)
    }

    @Test
    fun roundTripsAliasAndPinnedWithSpecialCharacters() {
        val original = AdbDevice(
            id = "10.0.0.12:5555",
            name = "Google|Pixel%9",
            host = "10.0.0.12",
            port = 5555,
            connectionState = ConnectionState.Connected,
            alias = "客厅|电视%1",
            pinned = true,
        )
        val encoded = RecentDeviceCodec.encode(original)
        val decoded = RecentDeviceCodec.decode(encoded)
        assertNotNull(decoded)
        requireNotNull(decoded)
        assertEquals(original.id, decoded.id)
        assertEquals(original.name, decoded.name)
        assertEquals("客厅|电视%1", decoded.alias)
        assertEquals("客厅|电视%1", decoded.displayName)
        assertTrue(decoded.pinned)
        assertEquals(ConnectionState.Disconnected, decoded.connectionState)
    }
}
