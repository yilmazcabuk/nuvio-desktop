package com.nuvio.app.core.auth

import kotlin.test.Test
import kotlin.test.assertEquals

class DeviceNameTest {
    @Test
    fun combinesManufacturerAndModelWithoutRepeatingManufacturer() {
        assertEquals(
            "Samsung SM-S918B",
            formatDeviceName("Samsung", "SM-S918B", "Android device"),
        )
        assertEquals(
            "Google Pixel 9",
            formatDeviceName("Google", "Google Pixel 9", "Android device"),
        )
    }
}
