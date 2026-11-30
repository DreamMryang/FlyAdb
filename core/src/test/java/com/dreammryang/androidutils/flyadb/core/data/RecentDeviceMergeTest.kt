package com.dreammryang.androidutils.flyadb.core.data

import com.dreammryang.androidutils.flyadb.core.model.AdbDevice
import com.dreammryang.androidutils.flyadb.core.model.ConnectionState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecentDeviceMergeTest {
    @Test
    fun updatesPortAndPreservesAliasAndPinnedForSameSerial() {
        val existing = listOf(
            AdbDevice(
                id = "wifi:SERIAL_A",
                name = "Xiaomi 14",
                host = "192.168.1.10",
                port = 37111,
                connectionState = ConnectionState.Disconnected,
                alias = "主力机",
                pinned = true,
            ),
            AdbDevice(
                id = "wifi:SERIAL_B",
                name = "Pixel 9",
                host = "192.168.1.20",
                port = 38222,
                connectionState = ConnectionState.Disconnected,
            ),
        )

        val reconnected = AdbDevice(
            id = "wifi:SERIAL_A",
            name = "Xiaomi 14",
            host = "192.168.1.11",
            port = 41999,
            connectionState = ConnectionState.Connected,
        )

        val merged = mergeRecentDeviceList(existing, reconnected)
        assertEquals(2, merged.size)
        val first = merged.first()
        assertEquals("wifi:SERIAL_A", first.id)
        assertEquals("192.168.1.11", first.host)
        assertEquals(41999, first.port)
        assertEquals("主力机", first.alias)
        assertTrue(first.pinned)
    }

    @Test
    fun migratesLegacyHostPortEntriesIntoStableSerialEntry() {
        val existing = listOf(
            AdbDevice(
                id = "192.168.1.10:35001",
                name = "Xiaomi 14",
                host = "192.168.1.10",
                port = 35001,
                connectionState = ConnectionState.Disconnected,
                alias = "测试机",
                pinned = true,
            ),
            AdbDevice(
                id = "192.168.1.10:36002",
                name = "Xiaomi 14",
                host = "192.168.1.10",
                port = 36002,
                connectionState = ConnectionState.Disconnected,
            ),
        )

        val reconnected = AdbDevice(
            id = "wifi:SERIAL_A",
            name = "Xiaomi 14",
            host = "192.168.1.10",
            port = 42003,
            connectionState = ConnectionState.Connected,
        )

        val merged = mergeRecentDeviceList(
            current = existing,
            device = reconnected,
            replaceIds = setOf("192.168.1.10:35001", "192.168.1.10:36002"),
        )
        assertEquals(1, merged.size)
        assertEquals("wifi:SERIAL_A", merged[0].id)
        assertEquals(42003, merged[0].port)
        assertEquals("测试机", merged[0].alias)
        assertTrue(merged[0].pinned)
    }
}
