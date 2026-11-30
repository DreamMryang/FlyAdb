package com.dreammryang.androidutils.flyadb.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * Unified crisp rounded-stroke vector icon set for FlyAdb.
 */
object AppIcons {
    // Navigation & Core
    val Connect = icon("Connect", "M10 13 A5 5 0 0 0 17.54 13.54 L20.54 10.54 A5 5 0 0 0 13.46 3.46 L11.75 5.17 M14 11 A5 5 0 0 0 6.46 10.46 L3.46 13.46 A5 5 0 0 0 10.54 20.54 L12.25 18.83")
    val Device = icon("Device", "M7 2 H17 Q19 2 19 4 V20 Q19 22 17 22 H7 Q5 22 5 20 V4 Q5 2 7 2 Z M10 18.5 H14")
    val Workbench = icon("Workbench", "M4 4 H10 V10 H4 Z M14 4 H20 V10 H14 Z M4 14 H10 V20 H4 Z M14 14 H20 V20 H14 Z")
    val Apps = icon("Apps", "M4 5 Q4 4 5 4 H9 Q10 4 10 5 V9 Q10 10 9 10 H5 Q4 10 4 9 Z M14 5 Q14 4 15 4 H19 Q20 4 20 5 V9 Q20 10 19 10 H15 Q14 10 14 9 Z M4 15 Q4 14 5 14 H9 Q10 14 10 15 V19 Q10 20 9 20 H5 Q4 20 4 19 Z M17 14 V20 M14 17 H20")
    val Settings = icon("Settings", "M12 9 A3 3 0 1 0 12 15 A3 3 0 1 0 12 9 M19.4 15 A1.65 1.65 0 0 0 19.73 16.82 L19.79 16.88 A2 2 0 1 1 16.96 19.71 L16.9 19.65 A1.65 1.65 0 0 0 15.08 19.32 A1.65 1.65 0 0 0 14 20.85 V21 A2 2 0 1 1 10 21 V20.91 A1.65 1.65 0 0 0 8.92 19.38 A1.65 1.65 0 0 0 7.1 19.71 L7.04 19.77 A2 2 0 1 1 4.21 16.94 L4.27 16.88 A1.65 1.65 0 0 0 4.6 15.06 A1.65 1.65 0 0 0 3.07 14 H3 A2 2 0 1 1 3 10 H3.09 A1.65 1.65 0 0 0 4.62 8.92 A1.65 1.65 0 0 0 4.29 7.1 L4.23 7.04 A2 2 0 1 1 7.06 4.21 L7.12 4.27 A1.65 1.65 0 0 0 8.94 4.6 H9 A1.65 1.65 0 0 0 10 3.09 V3 A2 2 0 1 1 14 3 V3.09 A1.65 1.65 0 0 0 15.08 4.62 A1.65 1.65 0 0 0 16.9 4.29 L16.96 4.23 A2 2 0 1 1 19.79 7.06 L19.73 7.12 A1.65 1.65 0 0 0 19.4 8.94 V9 A1.65 1.65 0 0 0 20.91 10 H21 A2 2 0 1 1 21 14 H20.91 A1.65 1.65 0 0 0 19.4 15 Z")

    // Common Directional & Actions
    val Back = icon("Back", "M19 12 H5 M12 19 L5 12 L12 5")
    val Close = icon("Close", "M18 6 L6 18 M6 6 L18 18")
    val Check = icon("Check", "M20 6 L9 17 L4 12")
    val Add = icon("Add", "M12 5 V19 M5 12 H19")
    val More = icon("More", "M12 5 V5.01 M12 12 V12.01 M12 19 V19.01")
    val Search = icon("Search", "M11 4 A7 7 0 1 0 11 18 A7 7 0 1 0 11 4 M20 20 L16.35 16.35")
    val Refresh = icon("Refresh", "M21 12 A9 9 0 1 1 18.36 5.64 L21 8 M21 3 V8 H16")
    val ChevronRight = icon("ChevronRight", "M9 18 L15 12 L9 6")
    val ChevronLeft = icon("ChevronLeft", "M15 18 L9 12 L15 6")
    val ChevronUp = icon("ChevronUp", "M18 15 L12 9 L6 15")
    val ChevronDown = icon("ChevronDown", "M6 9 L12 15 L18 9")
    val Copy = icon("Copy", "M9 9 H19 Q20 9 20 10 V19 Q20 20 19 20 H9 Q8 20 8 19 V10 Q8 9 9 9 Z M5 15 H4 Q3 15 3 14 V5 Q3 4 4 4 H13 Q14 4 14 5 V6")
    val Delete = icon("Delete", "M3 6 H21 M8 6 V4 Q8 3 9 3 H15 Q16 3 16 4 V6 M19 6 L18 20 Q18 21 17 21 H7 Q6 21 6 20 L5 6 M10 11 V17 M14 11 V17")
    val Edit = icon("Edit", "M16.5 3.5 A2.12 2.12 0 0 1 19.5 6.5 L7 19 L3 20 L4 16 Z")
    val Pin = icon("Pin", "M12 17 V22 M5 17 H19 V15 L17 13 V7 L18 5 V3 H6 V5 L7 7 V13 L5 15 Z")
    val Bookmark = icon("Bookmark", "M6 3 H18 Q19 3 19 4 V21 L12 17 L5 21 V4 Q5 3 6 3 Z")
    val BookmarkAdd = icon("BookmarkAdd", "M6 3 H18 Q19 3 19 4 V21 L12 17 L5 21 V4 Q5 3 6 3 Z M12 7.5 V12.5 M9.5 10 H14.5")
    val DragHandle = icon("DragHandle", "M9 6 H9.01 M15 6 H15.01 M9 12 H9.01 M15 12 H15.01 M9 18 H9.01 M15 18 H15.01")
    val History = icon("History", "M3 12 A9 9 0 1 0 5.64 5.64 L3 8 M3 3 V8 H8 M12 7 V12 L15 14")
    val Disconnect = icon("Disconnect", "M18.36 6.64 A9 9 0 1 1 5.64 6.64 M12 2 V12")
    val SelectAll = icon("SelectAll", "M9 11 L12 14 L22 4 M21 12 V19 Q21 21 19 21 H5 Q3 21 3 19 V5 Q3 3 5 3 H16")

    // Connectivity & Discovery
    val Wifi = icon("Wifi", "M2 9 Q12 1 22 9 M5 12.5 Q12 6.5 19 12.5 M8.5 16 Q12 13 15.5 16 M12 19.5 L12.01 19.5")
    val Usb = icon("Usb", "M12 3 V19 M9 6 L12 3 L15 6 M12 14 L7 11 V8 M7 7 A1 1 0 1 0 7 9 A1 1 0 1 0 7 7 M12 16 L17 13 V10 M16 8 H18 V10 H16 Z M10 19 H14 V21 H10 Z")
    val Radar = icon("Radar", "M12 12 L18.3 5.7 M12 3 A9 9 0 1 0 21 12 M12 7 A5 5 0 1 0 17 12 M12 12 L12.01 12")

    // Tools & Features
    val DeviceApps = icon("DeviceApps", "M7 2 H17 Q19 2 19 4 V20 Q19 22 17 22 H7 Q5 22 5 20 V4 Q5 2 7 2 M9 7 H10 M14 7 H15 M9 11 H10 M14 11 H15 M10 18 H14")
    val Install = icon("Install", "M12 3 V15 M8 11 L12 15 L16 11 M4 17 V19 Q4 21 6 21 H18 Q20 21 20 19 V17")
    val Download = icon("Download", "M21 15 V19 Q21 21 19 21 H5 Q3 21 3 19 V15 M7 10 L12 15 L17 10 M12 15 V3")
    val Upload = icon("Upload", "M21 15 V19 Q21 21 19 21 H5 Q3 21 3 19 V15 M17 8 L12 3 L7 8 M12 3 V15")
    val Terminal = icon("Terminal", "M4 4 H20 Q21 4 21 5 V19 Q21 20 20 20 H4 Q3 20 3 19 V5 Q3 4 4 4 M7 9 L10 12 L7 15 M12 15 H17")
    val Mirror = icon("Mirror", "M3 5 Q3 3 5 3 H19 Q21 3 21 5 V15 Q21 17 19 17 H5 Q3 17 3 15 Z M8 21 H16 M12 17 V21")
    val Remote = icon("Remote", "M8 2 H16 Q18 2 18 4 V20 Q18 22 16 22 H8 Q6 22 6 20 V4 Q6 2 8 2 M12 5 V6 M9 10 H15 M12 7 V13 M9 17 H9.1 M15 17 H15.1")
    val Screenshot = icon("Screenshot", "M4 8 V6 Q4 4 6 4 H8 M16 4 H18 Q20 4 20 6 V8 M20 16 V18 Q20 20 18 20 H16 M8 20 H6 Q4 20 4 18 V16 M9 12 A3 3 0 1 0 15 12 A3 3 0 1 0 9 12")
    val Logs = icon("Logs", "M14 2 H6 Q4 2 4 4 V20 Q4 22 6 22 H18 Q20 22 20 20 V8 Z M14 2 V8 H20 M8 13 H16 M8 17 H13")
    val Folder = icon("Folder", "M3 6 Q3 4 5 4 H9 L11 6 H19 Q21 6 21 8 V18 Q21 20 19 20 H5 Q3 20 3 18 Z")
    val FolderPlus = icon("FolderPlus", "M3 6 Q3 4 5 4 H9 L11 6 H19 Q21 6 21 8 V18 Q21 20 19 20 H5 Q3 20 3 18 Z M12 10 V16 M9 13 H15")
    val File = icon("File", "M14 2 H6 Q4 2 4 4 V20 Q4 22 6 22 H18 Q20 22 20 20 V8 Z M14 2 V8 H20")
    val SplitPane = icon("SplitPane", "M4 4 H20 Q21 4 21 5 V19 Q21 20 20 20 H4 Q3 20 3 19 V5 Q3 4 4 4 Z M12 4 V20")
    val Sync = icon("Sync", "M7 16 L3 12 L7 8 M3 12 H17 M17 8 L21 12 L17 16 M21 12 H7")
    val Freeze = icon("Freeze", "M12 2 V22 M2 12 H22 M4.93 4.93 L19.07 19.07 M19.07 4.93 L4.93 19.07")
    val Flash = icon("Flash", "M13 2 L3 14 H12 L11 22 L21 10 H12 Z")

    // Media, Mirror & Remote Controls
    val Play = icon("Play", "M6 4 L20 12 L6 20 Z")
    val Stop = icon("Stop", "M6 6 H18 V18 H6 Z")
    val Send = icon("Send", "M22 2 L11 13 M22 2 L15 22 L11 13 L2 9 Z")
    val Home = icon("Home", "M3 10.5 L12 3 L21 10.5 V20 Q21 21 20 21 H15 V14 H9 V21 H4 Q3 21 3 20 Z")
    val PlayPause = icon("PlayPause", "M4 5 L13 12 L4 19 Z M16 6 V18 M20 6 V18")
    val RecentTasks = icon("RecentTasks", "M6 4 H18 Q20 4 20 6 V18 Q20 20 18 20 H6 Q4 20 4 18 V6 Q4 4 6 4 Z")
    val Power = icon("Power", "M12 2 V12 M7.1 5.1 A8 8 0 1 0 16.9 5.1")
    val Wake = icon("Wake", "M12 7 A5 5 0 1 0 12 17 A5 5 0 1 0 12 7 M12 2 V4 M12 20 V22 M2 12 H4 M20 12 H22 M5 5 L6.5 6.5 M17.5 17.5 L19 19 M19 5 L17.5 6.5 M6.5 17.5 L5 19")
    val Sleep = icon("Sleep", "M19 15 A8 8 0 0 1 9 5 A8 8 0 1 0 19 15 Z")
    val VolumeUp = icon("VolumeUp", "M3 9 H7 L12 5 V19 L7 15 H3 Z M16 8.5 Q19.5 12 16 15.5 M18.5 6 Q23 12 18.5 18")
    val VolumeDown = icon("VolumeDown", "M3 9 H7 L12 5 V19 L7 15 H3 Z M16 9 Q19 12 16 15")
    val VolumeOff = icon("VolumeOff", "M3 9 H7 L12 5 V19 L7 15 H3 Z M16 9 L21 15 M21 9 L16 15")
    val SkipNext = icon("SkipNext", "M5 5 L15 12 L5 19 Z M19 5 V19")
    val SkipPrevious = icon("SkipPrevious", "M19 5 L9 12 L19 19 Z M5 5 V19")
    val Keyboard = icon("Keyboard", "M3 6 H21 V18 H3 Z M6 9 H7 M10 9 H11 M14 9 H15 M18 9 H19 M6 12 H7 M10 12 H11 M14 12 H15 M18 12 H19 M7 15 H17")

    // Settings & Status
    val Palette = icon("Palette", "M12 2 A10 10 0 0 0 12 22 A2.5 2.5 0 0 0 14.5 19.5 C14.5 18.8 14.2 18.2 13.8 17.8 C13.4 17.4 13.2 16.8 13.2 16.2 A2.5 2.5 0 0 1 15.7 13.7 H17.5 A4.5 4.5 0 0 0 22 9.2 C22 5.2 17.5 2 12 2 Z M7.5 10.5 L7.51 10.5 M10.5 7.5 L10.51 7.5 M14.5 7.5 L14.51 7.5")
    val Translate = icon("Translate", "M4 5 H14 M9 3 V5 M6 5 Q6.5 11.5 12.5 14 M11.5 5 Q10.5 11 4 14 M13 19 L17 10 L21 19 M14.5 16 H19.5")
    val Timer = icon("Timer", "M10 2 H14 M12 14 L15 11 M12 6 A8 8 0 1 0 12 22 A8 8 0 1 0 12 6")
    val Tune = icon("Tune", "M4 6 H20 M8 4 V8 M4 12 H20 M16 10 V14 M4 18 H20 M10 16 V20")
    val Info = icon("Info", "M12 3 A9 9 0 1 0 12 21 A9 9 0 1 0 12 3 M12 16 V12 M12 8 H12.01")
    val Warning = icon("Warning", "M10.29 3.86 L1.82 18 A2 2 0 0 0 3.54 21 H20.46 A2 2 0 0 0 22.18 18 L13.71 3.86 A2 2 0 0 0 10.29 3.86 Z M12 9 V13 M12 17 H12.01")
    val CheckCircle = icon("CheckCircle", "M22 11.08 V12 A10 10 0 1 1 16.07 2.86 M22 4 L12 14.01 L9 11.01")
    val Code = icon("Code", "M16 18 L22 12 L16 6 M8 6 L2 12 L8 18")

    private fun icon(name: String, path: String): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).addPath(
        pathData = PathParser().parsePathString(path).toNodes(),
        stroke = SolidColor(Color.Black),
        strokeLineWidth = 1.85f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
    ).build()
}
