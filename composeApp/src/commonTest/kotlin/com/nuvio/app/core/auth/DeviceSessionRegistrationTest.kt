package com.nuvio.app.core.auth

import kotlin.test.Test
import kotlin.test.assertEquals

class DeviceSessionRegistrationTest {
    @Test
    fun buildsOfficialClientRegistrationPayload() {
        val params = buildDeviceRegistrationParams(
            installationId = "nuvio-desktop-installation",
            clientVersion = "1.2.3",
            metadata = DeviceClientMetadata(
                clientName = "Nuvio Desktop",
                deviceName = "Living Room PC",
                platform = "Windows 11",
            ),
        )

        assertEquals("nuvio-desktop-installation", params.getValue("p_installation_id").toString().trim('"'))
        assertEquals("Nuvio Desktop", params.getValue("p_client_name").toString().trim('"'))
        assertEquals("1.2.3", params.getValue("p_client_version").toString().trim('"'))
        assertEquals("Windows 11", params.getValue("p_platform").toString().trim('"'))
        assertEquals("Living Room PC", params.getValue("p_device_name").toString().trim('"'))
    }
}
