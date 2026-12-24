package id.smartagro.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], shadows = [WindowsAtomicFileShadow::class])
class PlantLookTest {
    @Test fun catalogLooksAndSearch() {
        val looks = mapOf(
            1 to PlantLook.Cabai, 2 to PlantLook.Bawang, 3 to PlantLook.Anggrek, 4 to PlantLook.Berbunga,
            5 to PlantLook.Berbunga, 101 to PlantLook.Perdu, 102 to PlantLook.DaunLebar, 103 to PlantLook.DaunTegak,
            104 to PlantLook.Menjuntai, 105 to PlantLook.Berdaging, 106 to PlantLook.Berbunga,
        )
        assertEquals(looks, SpeciesCatalog.all.associate { it.speciesId to lookOf(it.speciesId) })
        assertEquals(PlantLook.DaunLebar, lookOf(2146))
        assertEquals((101..106).toList(), SpeciesCatalog.all.filter { it.generic }.map { it.speciesId })
        assertEquals((1..5).toList(), SpeciesCatalog.search("").map { it.speciesId })
        assertTrue(SpeciesCatalog.search("daun", true).isEmpty())
        assertFalse(SpeciesCatalog.ofCrop("Perdu").generic)
        assertEquals("Monstera" to 102, SpeciesCatalog.ofCrop("Monstera").let { it.name to it.speciesId })
        assertEquals(5, SpeciesCatalog.ofCrop("Kembang bokor").speciesId)
        assertEquals(5, SpeciesCatalog.search("hydrangea").single().speciesId)
    }

    @Test fun namedPlantsAndShapes() {
        fun known(id: Int, vararg names: String) = names.forEach {
            assertEquals(it, PlantGuess.Known(SpeciesCatalog.byCode(id)!!), guessPlant(it))
        }
        fun shaped(id: Int, vararg names: String) = names.forEach {
            assertEquals(it, PlantGuess.Shaped(SpeciesCatalog.byCode(id)!!), guessPlant(it))
        }
        known(1, "cabai hias", "Caba\u00ed", "lombok", "capsicum annuum")
        known(2, "bawang merah", "brambang")
        known(3, "anggrek", "anggrek hitam", "anggrek mawar")
        known(4, "Peoni", "mawar cina")
        known(5, "Hortensia", "hydrangea", "kembang bokor", "bunga bokor")
        shaped(101, "tomat ceri", "mawar", "tomat sirih", "tomat mon")
        shaped(102, "si monstera ibu", "mon", "tomat monstera", "sri rejeki")
        shaped(103, "bawang putih", "bawang bombai", "daun bawang", "lidah mertua", "lili paris")
        shaped(104, "sirih tomat", "janda bolong", "sirih gading tomat", "ivy")
        shaped(105, "lidah buaya", "kaktus", "aloe")
        shaped(106, "krisan", "bunga matahari")
        for (word in listOf("", "mo", "otomatis", "xmonstera", "xcabai", "tanaman ibu")) {
            assertEquals(word, PlantGuess.Unknown, guessPlant(word))
        }
    }

    @Test fun potColourIsLocalToEachPotAndFallsBackOnBadData() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tones = PotTones(context)
        assertEquals(PotTone.Terakota, defaultTone(PlantLook.Cabai))
        assertEquals(PotTone.Seladon, defaultTone(PlantLook.Bawang))
        assertEquals(PotTone.Biru, defaultTone(PlantLook.Berbunga))
        assertEquals(PotTone.entries.toSet(), PlantLook.entries.map(::defaultTone).toSet())
        tones.set("a", PotTone.Arang)
        assertEquals(PotTone.Arang, PotTones(context).of("a", PlantLook.Cabai))
        assertEquals(PotTone.Terakota, tones.of("b", PlantLook.Cabai))
        context.getSharedPreferences("pot-tones", 0).edit().putString("a", "rusak").putInt("b", 3).apply()
        assertEquals(PotTone.Seladon, tones.of("a", PlantLook.Bawang))
        assertEquals(PotTone.Biru, tones.of("b", PlantLook.Berbunga))
    }
}
