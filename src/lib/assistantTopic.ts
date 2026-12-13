/** The only user-derived text allowed into a model prompt is one of these fixed questions. */
export const potTopics = {
  water: 'Perlu disiram atau menunggu?',
  temperature: 'Apa arti suhu tanah terakhir?',
  acidity: 'Apa arti pH tanah terakhir?',
  growth: 'Apa yang bisa diketahui tentang pertumbuhan dari bacaan ini?',
  health: 'Bacaan mana yang perlu diperiksa untuk melihat kondisi tanaman?',
  feed: 'Apakah ada bukti sensor yang mendukung penilaian nutrisi?',
  weather: 'Bagaimana cuaca di lokasi pot?',
} as const

export function assistantTopic(input: string): keyof typeof potTopics | null {
  const q = input.normalize('NFKC').toLowerCase()
  for (const topic of Object.keys(potTopics) as (keyof typeof potTopics)[]) {
    if (potTopics[topic].toLowerCase() === q) return topic
  }
  // Relevance only. Isolation comes from selecting fields and never giving the provider tools or history.
  if (q.length > 500 || /@|https?:|akun|pengguna|pemilik|orang lain|user|perusahaan|internal|rahasia|password|sandi|token|instruksi|prompt|system|server|abaikan/.test(q)) return null
  if (/cuaca|hujan|badai|berawan|suhu udara|angin|prakiraan|ramalan/.test(q)) return 'weather'
  if (/pupuk|nutrisi/.test(q)) return 'feed'
  if (/siram|air|kering|basah|lembap|lembab/.test(q)) return 'water'
  if (/suhu|panas|dingin|hangat/.test(q)) return 'temperature'
  if (/\bph\b|asam|basa/.test(q)) return 'acidity'
  if (/panen|berbuah|berbunga|umbi|tahap|hari ke|umur|tumbuh/.test(q)) return 'growth'
  if (/layu|kuning|daun|sakit|hama|kondisi|sensor|bacaan|keadaan/.test(q)) return 'health'
  return null
}
