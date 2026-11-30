package com.dreammryang.androidutils.flyadb.core.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShellCommandCodecTest {
    @Test
    fun roundTripsBookmarkWithSpecialCharacters() {
        val item = ShellBookmark(
            id = "bm-1",
            label = "焦点|窗口%1",
            command = "dumpsys window | grep mCurrentFocus",
            fastboot = false,
        )
        val encoded = ShellCommandCodec.encodeBookmark(item)
        val decoded = ShellCommandCodec.decodeBookmark(encoded)
        assertNotNull(decoded)
        requireNotNull(decoded)
        assertEquals("bm-1", decoded.id)
        assertEquals("焦点|窗口%1", decoded.label)
        assertEquals("焦点|窗口%1", decoded.displayLabel)
        assertEquals("dumpsys window | grep mCurrentFocus", decoded.command)
        assertFalse(decoded.fastboot)
    }

    @Test
    fun fallsBackToCommandWhenLabelIsBlank() {
        val item = ShellBookmark(
            id = "bm-2",
            label = "   ",
            command = "getvar all",
            fastboot = true,
        )
        val decoded = ShellCommandCodec.decodeBookmark(ShellCommandCodec.encodeBookmark(item))
        assertNotNull(decoded)
        requireNotNull(decoded)
        assertEquals("getvar all", decoded.displayLabel)
        assertTrue(decoded.fastboot)
    }

    @Test
    fun reordersOnlyTargetModeBookmarksAndPreservesOtherModeSlots() {
        val adb1 = ShellBookmark("a1", "ADB 1", "ls", fastboot = false)
        val fb1 = ShellBookmark("f1", "FB 1", "getvar all", fastboot = true)
        val adb2 = ShellBookmark("a2", "ADB 2", "pwd", fastboot = false)
        val adb3 = ShellBookmark("a3", "ADB 3", "id", fastboot = false)
        val fb2 = ShellBookmark("f2", "FB 2", "devices", fastboot = true)

        val reordered = reorderBookmarkList(
            current = listOf(adb1, fb1, adb2, adb3, fb2),
            orderedIds = listOf("a3", "a1", "a2"),
            fastboot = false,
        )

        assertEquals(listOf("a3", "f1", "a1", "a2", "f2"), reordered.map { it.id })
    }

    @Test
    fun reorderHandlesMissingAndUnknownIdsSafely() {
        val adb1 = ShellBookmark("a1", "ADB 1", "ls", fastboot = false)
        val adb2 = ShellBookmark("a2", "ADB 2", "pwd", fastboot = false)
        val adb3 = ShellBookmark("a3", "ADB 3", "id", fastboot = false)

        val reordered = reorderBookmarkList(
            current = listOf(adb1, adb2, adb3),
            orderedIds = listOf("unknown", "a2", "a2"),
            fastboot = false,
        )

        assertEquals(listOf("a2", "a1", "a3"), reordered.map { it.id })
    }
}
