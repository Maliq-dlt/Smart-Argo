package id.smartagro.app

import org.junit.Assert.*
import org.junit.Test

class DeviceSetupTest {
    @Test fun validatesFirmwareUtf8ByteLimits() {
        assertNotNull(wifiFormError("", ""))
        assertNotNull(wifiFormError("a".repeat(33), ""))
        assertNotNull(wifiFormError("rumah", "1234567"))
        assertNotNull(wifiFormError("rumah", "a".repeat(64)))
        assertNull(wifiFormError("rumah", ""))
        assertNull(wifiFormError("a".repeat(32), "a".repeat(63)))
        assertNotNull(wifiFormError("\u00e9".repeat(17), ""))
        assertNull(wifiFormError("\u00e9".repeat(16), "12345678"))
    }
    @Test fun acceptsOnlyPublicProductionProductLinks() {
        assertEquals("SA-123", productLinkSerial("https://live.smart-agro-demo.pages.dev/?serial=sa-123#ekosistem"))
        assertNull(productLinkSerial("https://evil.example/?serial=SA-123"))
        assertNull(productLinkSerial("http://live.smart-agro-demo.pages.dev/?serial=SA-123"))
        assertNull(productLinkSerial("https://live.smart-agro-demo.pages.dev/?serial=SA-1&serial=SA-2"))
        assertNull(productLinkSerial("https://live.smart-agro-demo.pages.dev:443/?serial=SA-1"))
        assertNull(productLinkSerial(null))
    }
    @Test fun parsesLiveCalibrationAdcAndChecksVoltageStability() {
        val parsed = parseCalibrationReading(org.json.JSONObject("""
            {"ok":true,"moisture_saved":true,"moisture_mv":1482,"ph_mv":1655,"moisture_at":"2026-12-09T01:00:00Z","ph_at":null}
        """.trimIndent()))
        assertNotNull(parsed)
        assertTrue(parsed!!.moistureSaved)
        assertEquals(1482, parsed.moistureMv)
        assertEquals(1655, parsed.phMv)
        assertNull(parsed.phAt)
        assertNull(parseCalibrationReading(org.json.JSONObject("""{"ok":false}""")))

        var window = listOf(1478, 1482, 1485)
        window = calibrationWindow(window, null)
        assertTrue(window.isEmpty())
        assertFalse(isVoltageStable(calibrationWindow(window, 1480)))
        assertFalse(isVoltageStable(listOf(1480, 1482)))
        assertFalse(isVoltageStable(listOf(1450, 1480, 1482)))
        assertTrue(isVoltageStable(listOf(1478, 1482, 1485)))
    }
}
