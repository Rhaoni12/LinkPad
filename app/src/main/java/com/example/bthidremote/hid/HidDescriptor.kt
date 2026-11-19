package com.example.bthidremote.hid

object HidDescriptor {
    const val REPORT_ID_KEYBOARD = 1
    const val REPORT_ID_CONSUMER = 2
    const val REPORT_ID_MOUSE = 3

    const val MOD_NONE = 0x00
    const val MOD_SHIFT = 0x02
    const val MOD_ALT = 0x04

    const val KEY_ENTER = 0x28
    const val KEY_ESC = 0x29
    const val KEY_BACKSPACE = 0x2A
    const val KEY_TAB = 0x2B
    const val KEY_SPACE = 0x2C
    const val KEY_RIGHT = 0x4F
    const val KEY_LEFT = 0x50
    const val KEY_DOWN = 0x51
    const val KEY_UP = 0x52
    const val KEY_APPLICATION = 0x65

    const val MEDIA_POWER = 0x0030
    const val MEDIA_SLEEP = 0x0032
    const val MEDIA_MENU = 0x0040
    const val MEDIA_MENU_PICK = 0x0041
    const val MEDIA_UP = 0x0042
    const val MEDIA_DOWN = 0x0043
    const val MEDIA_LEFT = 0x0044
    const val MEDIA_RIGHT = 0x0045
    const val MEDIA_FAST_FORWARD = 0x00B3
    const val MEDIA_REWIND = 0x00B4
    const val MEDIA_NEXT = 0x00B5
    const val MEDIA_PREV = 0x00B6
    const val MEDIA_STOP = 0x00B7
    const val MEDIA_PLAY_PAUSE = 0x00CD
    const val MEDIA_MUTE = 0x00E2
    const val MEDIA_VOL_UP = 0x00E9
    const val MEDIA_VOL_DOWN = 0x00EA
    const val MEDIA_SEARCH = 0x0221
    const val MEDIA_HOME = 0x0223
    const val MEDIA_BACK = 0x0224

    val CHAR_MAP: Map<Char, Pair<Int, Int>> = buildMap {
        var code = 0x04
        for (c in 'a'..'z') {
            put(c, MOD_NONE to code)
            put(c.uppercaseChar(), MOD_SHIFT to code)
            code++
        }
        val digits = listOf('1', '2', '3', '4', '5', '6', '7', '8', '9', '0')
        val shiftedDigits = listOf('!', '@', '#', '$', '%', '^', '&', '*', '(', ')')
        for (i in digits.indices) {
            val k = 0x1E + i
            put(digits[i], MOD_NONE to k)
            put(shiftedDigits[i], MOD_SHIFT to k)
        }
        put('\n', MOD_NONE to KEY_ENTER)
        put(' ', MOD_NONE to KEY_SPACE)
        put('-', MOD_NONE to 0x2D)
        put('_', MOD_SHIFT to 0x2D)
        put('=', MOD_NONE to 0x2E)
        put('+', MOD_SHIFT to 0x2E)
        put('[', MOD_NONE to 0x2F)
        put('{', MOD_SHIFT to 0x2F)
        put(']', MOD_NONE to 0x30)
        put('}', MOD_SHIFT to 0x30)
        put('\\', MOD_NONE to 0x31)
        put('|', MOD_SHIFT to 0x31)
        put(';', MOD_NONE to 0x33)
        put(':', MOD_SHIFT to 0x33)
        put('\'', MOD_NONE to 0x34)
        put('"', MOD_SHIFT to 0x34)
        put('`', MOD_NONE to 0x35)
        put('~', MOD_SHIFT to 0x35)
        put(',', MOD_NONE to 0x36)
        put('<', MOD_SHIFT to 0x36)
        put('.', MOD_NONE to 0x37)
        put('>', MOD_SHIFT to 0x37)
        put('/', MOD_NONE to 0x38)
        put('?', MOD_SHIFT to 0x38)
    }

    val DESCRIPTOR: ByteArray = byteArrayOf(
        // Report ID 1: Keyboard
        0x05.toByte(), 0x01.toByte(),
        0x09.toByte(), 0x06.toByte(),
        0xA1.toByte(), 0x01.toByte(),
        0x85.toByte(), 0x01.toByte(),
        0x05.toByte(), 0x07.toByte(),
        0x19.toByte(), 0xE0.toByte(),
        0x29.toByte(), 0xE7.toByte(),
        0x15.toByte(), 0x00.toByte(),
        0x25.toByte(), 0x01.toByte(),
        0x75.toByte(), 0x01.toByte(),
        0x95.toByte(), 0x08.toByte(),
        0x81.toByte(), 0x02.toByte(),
        0x95.toByte(), 0x01.toByte(),
        0x75.toByte(), 0x08.toByte(),
        0x81.toByte(), 0x01.toByte(),
        0x95.toByte(), 0x06.toByte(),
        0x75.toByte(), 0x08.toByte(),
        0x15.toByte(), 0x00.toByte(),
        0x25.toByte(), 0x65.toByte(),
        0x05.toByte(), 0x07.toByte(),
        0x19.toByte(), 0x00.toByte(),
        0x29.toByte(), 0x65.toByte(),
        0x81.toByte(), 0x00.toByte(),
        0xC0.toByte(),

        // Report ID 2: Consumer Control (Media)
        0x05.toByte(), 0x0C.toByte(),
        0x09.toByte(), 0x01.toByte(),
        0xA1.toByte(), 0x01.toByte(),
        0x85.toByte(), 0x02.toByte(),
        0x19.toByte(), 0x00.toByte(),
        0x2A.toByte(), 0x9C.toByte(), 0x02.toByte(),
        0x15.toByte(), 0x00.toByte(),
        0x26.toByte(), 0x9C.toByte(), 0x02.toByte(),
        0x95.toByte(), 0x01.toByte(),
        0x75.toByte(), 0x10.toByte(),
        0x81.toByte(), 0x00.toByte(),
        0xC0.toByte(),

        // Report ID 3: Mouse
        0x05.toByte(), 0x01.toByte(),
        0x09.toByte(), 0x02.toByte(),
        0xA1.toByte(), 0x01.toByte(),
        0x85.toByte(), 0x03.toByte(),
        0x09.toByte(), 0x01.toByte(),
        0xA1.toByte(), 0x00.toByte(),
        0x05.toByte(), 0x09.toByte(),
        0x19.toByte(), 0x01.toByte(),
        0x29.toByte(), 0x03.toByte(),
        0x15.toByte(), 0x00.toByte(),
        0x25.toByte(), 0x01.toByte(),
        0x95.toByte(), 0x03.toByte(),
        0x75.toByte(), 0x01.toByte(),
        0x81.toByte(), 0x02.toByte(),
        0x95.toByte(), 0x01.toByte(),
        0x75.toByte(), 0x05.toByte(),
        0x81.toByte(), 0x01.toByte(),
        0x05.toByte(), 0x01.toByte(),
        0x09.toByte(), 0x30.toByte(),
        0x09.toByte(), 0x31.toByte(),
        0x09.toByte(), 0x38.toByte(),
        0x15.toByte(), 0x81.toByte(),
        0x25.toByte(), 0x7F.toByte(),
        0x75.toByte(), 0x08.toByte(),
        0x95.toByte(), 0x03.toByte(),
        0x81.toByte(), 0x06.toByte(),
        0xC0.toByte(),
        0xC0.toByte()
    )
}
