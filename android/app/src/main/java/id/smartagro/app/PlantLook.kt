package id.smartagro.app

import android.content.Context

internal enum class PlantLook { Cabai, Bawang, Anggrek, Berbunga, Perdu, DaunLebar, DaunTegak, Menjuntai, Berdaging }

internal fun lookOf(speciesId: Int): PlantLook = when (speciesId) {
    1 -> PlantLook.Cabai
    2 -> PlantLook.Bawang
    3 -> PlantLook.Anggrek
    4, 5, 106 -> PlantLook.Berbunga
    101 -> PlantLook.Perdu
    103 -> PlantLook.DaunTegak
    104 -> PlantLook.Menjuntai
    105 -> PlantLook.Berdaging
    else -> PlantLook.DaunLebar
}

internal sealed interface PlantGuess {
    data class Known(val species: SpeciesSpec) : PlantGuess
    data class Shaped(val form: SpeciesSpec) : PlantGuess
    data object Unknown : PlantGuess
}

private val uprightOnions = listOf("bawang putih", "bawang bombai", "bawang bombay", "daun bawang")
private val shapeWords = mapOf(
    101 to listOf("tomat", "terong", "terung", "mawar", "melati", "kemangi", "mint", "rosemary",
        "stroberi", "jeruk", "lemon", "kopi", "bidara", "seledri", "bayam", "kangkung", "basil", "oregano", "jambu"),
    102 to listOf("monstera", "aglonema", "aglaonema", "sri rejeki", "sri rezeki", "keladi", "caladium",
        "philodendron", "calathea", "pisang", "talas", "sawi", "pakcoy", "selada", "alocasia", "kuping gajah", "puring"),
    103 to uprightOnions + listOf("lidah mertua", "sansevieria", "serai", "sereh", "lili paris",
        "dracaena", "pandan", "palem", "bambu", "jahe", "kunyit", "kucai"),
    104 to listOf("sirih gading", "sirih", "pothos", "ivy", "hoya", "janda bolong", "dischidia", "tradescantia", "suplir"),
    105 to listOf("kaktus", "sukulen", "lidah buaya", "aloe", "echeveria", "jade", "haworthia", "sedum", "cocor bebek"),
    106 to listOf("krisan", "geranium", "begonia", "lavender", "matahari", "anthurium", "dahlia",
        "petunia", "kamboja", "tapak dara", "kembang sepatu", "bugenvil"),
)
private val namedPlants = SpeciesCatalog.all.filterNot { it.generic }.associateWith { s ->
    s.aliases + SpeciesCatalog.fold(s.name) + SpeciesCatalog.fold(s.latin).substringBefore(' ')
}

internal fun guessPlant(text: String): PlantGuess {
    val words = SpeciesCatalog.fold(text).split(Regex("[^\\p{L}\\p{N}]+"))
    var best: PlantGuess = PlantGuess.Unknown
    var longest = 0
    for ((i, word) in words.withIndex()) {
        if (word.length < 3) continue
        val pair = "$word " + words.getOrNull(i + 1).orEmpty()
        fun matches(key: String) = if (' ' in key) pair.startsWith(key)
            else word.startsWith(key) || key.startsWith(word)

        // The short alias "bawang" also occurs in names of other crops.
        val otherOnion = word == "bawang" && (words.getOrNull(i - 1) == "daun" || uprightOnions.any { pair.startsWith(it) })
        if (!otherOnion) {
            for ((plant, keys) in namedPlants) if (keys.any(::matches)) return PlantGuess.Known(plant)
        }
        for ((id, keys) in shapeWords) for (key in keys) {
            if (!matches(key)) continue
            val length = if (' ' in key) key.length else minOf(key.length, word.length)
            if (length > longest) {
                best = PlantGuess.Shaped(checkNotNull(SpeciesCatalog.byCode(id)))
                longest = length
            }
        }
    }
    return best
}

internal enum class PotTone(val label: String) {
    Terakota("Terakota"), Seladon("Seladon"), Biru("Biru muda"), Krem("Krem"), Arang("Arang")
}

internal fun defaultTone(look: PlantLook): PotTone = when (look) {
    PlantLook.Cabai, PlantLook.Perdu -> PotTone.Terakota
    PlantLook.Bawang, PlantLook.Menjuntai -> PotTone.Seladon
    PlantLook.Berbunga, PlantLook.DaunTegak -> PotTone.Biru
    PlantLook.Anggrek, PlantLook.DaunLebar -> PotTone.Krem
    PlantLook.Berdaging -> PotTone.Arang
}

// ponytail: colours live on this phone only. Sync them with the garden if they need to follow the owner.
internal class PotTones(context: Context) {
    private val prefs = context.getSharedPreferences("pot-tones", Context.MODE_PRIVATE)

    fun of(potId: String, look: PlantLook): PotTone {
        val saved = prefs.all[potId]
        return PotTone.entries.find { it.name == saved } ?: defaultTone(look)
    }

    fun clear() = prefs.edit().clear().apply()

    fun set(potId: String, tone: PotTone) {
        prefs.edit().putString(potId, tone.name).apply()
    }
}
