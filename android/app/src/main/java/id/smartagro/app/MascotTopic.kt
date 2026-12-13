package id.smartagro.app

/** Keep the owner's wording in sheet memory. Access control is enforced separately on the server. */
internal fun mascotTopic(question: String): String? {
    val q = question.lowercase()
    fun has(vararg words: String) = words.any { q.contains(it) }
    return when {
        has("@", "http", "akun", "pengguna", "user", "perusahaan", "internal", "sandi", "token", "prompt", "instruksi") -> null
        has("cuaca", "hujan", "angin", "suhu udara", "badai", "prakiraan") -> "Cuaca?"
        has("pupuk", "nutrisi") -> "Kapan terakhir dipupuk?"
        has("siram", "air", "kering", "basah", "lembap", "lembab") -> "Perlu disiram?"
        has("suhu", "panas", "dingin") -> "Suhu tanah?"
        has("ph", "asam", "basa") -> "pH tanah?"
        has("panen", "tumbuh", "umur", "berbuah", "berbunga") -> "Tahap pertumbuhan?"
        has("daun", "kuning", "layu", "hama", "sensor", "kondisi") -> "Bagaimana kondisi tanaman?"
        else -> null
    }
}
