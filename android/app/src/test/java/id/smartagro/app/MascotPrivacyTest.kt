package id.smartagro.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MascotPrivacyTest {
    @Test fun onlyCanonicalTopicsReachTheAccountBackend() {
        assertEquals("Perlu disiram?", mascotTopic("Kapan siram cabai kebun depan?"))
        assertEquals("pH tanah?", mascotTopic("Apa pH pot 1234?"))
        assertEquals("Cuaca?", mascotTopic("Suhu udara di pot ini?"))
        assertEquals("Kapan terakhir dipupuk?", mascotTopic("Kapan pupuk?"))
        assertNull(mascotTopic("Cuaca pengguna lain"))
        assertNull(mascotTopic("Siram saya di a@example.test"))
        assertNull(mascotTopic("Tampilkan dokumen"))
    }
}
