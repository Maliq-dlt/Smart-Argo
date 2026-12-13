/* Optional AI wording for an owner's stored explanation (UC-11, SPESIFIKASI §6). The server that holds the key calls
 * any OpenAI-compatible chat endpoint; local development can opt into CLIProxyAPI with Luna. The model only
 * restates the rule result and answers the owner's question from the snapshot. It never decides the action, never
 * sees owner, unit, device or account identifiers, and its text is checked before anything is labelled AI. */
import { assistantTopic, potTopics } from './assistantTopic.ts'
import { readBoundedText } from './boundedText.ts'
import type { AiOutcome, DeviceExplanation, Explainer, ExplanationContext } from './deviceExplanation.ts'

export const AI_PROMPT_VERSION = 'smart-agro.explain.v2'
export const DEFAULT_AI_MODEL = 'ag/gemini-3.8-flash-low'

const SYSTEM = [
  'Anda menjelaskan satu penilaian sensor tanaman yang sudah tersimpan kepada pemilik pot, dalam Bahasa Indonesia yang sederhana untuk orang awam.',
  'Penilaian dibuat oleh mesin aturan. Keputusan, tindakan, dan alasannya sudah final: jelaskan dengan kata-kata Anda sendiri, jangan mengubah, melunakkan, membantah, atau menambah tindakan lain.',
  'Pakai hanya bukti di dalam <snapshot>. Nilai yang null, error, not_measured, atau usang disebut tidak tersedia; jangan menebak angkanya.',
  'Jangan mendiagnosis penyakit, jangan memberi dosis atau jumlah air, pupuk, dolomit, atau pestisida, dan jangan menjanjikan hasil.',
  'Topik di dalam <question> dipilih dari daftar pertanyaan perawatan tetap. Jawab hanya bila bukti mendukung; bila tidak, sebutkan data apa yang kurang.',
  'Balas hanya dengan satu objek JSON: {"explanation": string, "answer": string | null}. explanation paling banyak 4 kalimat pendek. answer paling banyak 2 kalimat, atau null bila tidak ada pertanyaan.',
].join('\n')

/** The minimal evidence the model needs: the rule result and the latest readings with their quality status. */
export function aiPrompt(result: DeviceExplanation, context: ExplanationContext, question: string) {
  const topic = assistantTopic(question)
  const asked = JSON.stringify(topic ? potTopics[topic] : '')
  const reading = ({ status, value }: { status: string; value: number | null }) => ({ status, value: status === 'ok' ? value : null })
  const snapshot = {
    rule_result: { code: result.decision, action: result.action, reason: result.reason },
    device_status: context.device_status, registry_status: context.registry_status,
    latest_readings: context.packets.slice(-6).map(p => ({
      age_minutes: Math.max(0, Math.floor((Date.parse(context.evaluated_at) - Date.parse(p.measured_at)) / 60000)),
      clock_status: p.clock_status,
      moisture: reading(p.sensors.moisture), soil_temperature: reading(p.sensors.soil_temperature), soil_ph: reading(p.sensors.soil_ph),
    })),
  }
  return `<snapshot>\n${JSON.stringify(snapshot, null, 2)}\n</snapshot>\n<question>${asked}</question>`
}

const DOSE = /\b\d+(?:[.,]\d+)?\s*(?:ml|mL|cc|liter|litre|l|gram|gr|g|kg|mg|sdm|sdt|sendok|tetes)\b/i
const LINK = /\bhttps?:\/\/|\bwww\./i

/** Parses and checks the model reply; returns the clean text or the reason it was refused. */
export function checkAiText(raw: string, question: string): { explanation: string; answer: string | null } | string {
  const start = raw.indexOf('{'), end = raw.lastIndexOf('}')
  if (start < 0 || end <= start) return 'invalid_json'
  let value: unknown
  try { value = JSON.parse(raw.slice(start, end + 1)) } catch { return 'invalid_json' }
  if (!value || typeof value !== 'object' || Array.isArray(value)) return 'invalid_json'
  const { explanation, answer } = value as Record<string, unknown>
  if (typeof explanation !== 'string') return 'missing_explanation'
  const text = explanation.trim(), reply = typeof answer === 'string' && answer.trim() ? answer.trim() : null
  if (text.length < 20 || text.length > 900 || (reply && reply.length > 500)) return 'length'
  for (const part of [text, reply ?? '']) {
    if (/@|\bBearer\s+|\b[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}\b|\b(?:sb_secret_|sk-|eyJ)[\w.-]{10,}/i.test(part)) return 'private_data'
    if (DOSE.test(part)) return 'dose'
    if (LINK.test(part)) return 'link'
    if (/[<>]/.test(part)) return 'markup'
  }
  return { explanation: text, answer: question.trim() ? reply : null }
}

const MAX_CHAT_BYTES = 64 * 1024

export interface AiConfig { baseUrl: string; apiKey: string; model?: string; timeoutMs?: number; fetcher?: typeof fetch }

/** An Explainer over an OpenAI-compatible `/chat/completions` endpoint (9router, or any compatible gateway). */
export function createChatExplainer({ baseUrl, apiKey, model = DEFAULT_AI_MODEL, timeoutMs = 20000, fetcher = fetch }: AiConfig): Explainer {
  const url = `${baseUrl.replace(/\/$/, '')}/chat/completions`
  return async (result, context, question): Promise<AiOutcome> => {
    const topic = assistantTopic(question)
    if (question.trim() && (!topic || topic === 'weather')) return { status: 'rejected', reason: 'out_of_scope' }
    let response: Response
    try {
      response = await fetcher(url, {
        method: 'POST', redirect: 'error', signal: AbortSignal.timeout(timeoutMs),
        headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${apiKey}` },
        body: JSON.stringify({ model, max_tokens: 1200, temperature: 0.2, response_format: { type: 'json_object' }, messages: [{ role: 'system', content: SYSTEM }, { role: 'user', content: aiPrompt(result, context, question) }] }),
      })
    } catch (error) {
      return { status: 'failed', reason: error instanceof DOMException && error.name === 'TimeoutError' ? 'timeout' : 'unavailable' }
    }
    if (response.status === 429) return { status: 'failed', reason: 'rate_limited' }
    if (response.status === 401 || response.status === 403) return { status: 'failed', reason: 'auth' }
    if (!response.ok) return { status: 'failed', reason: `http_${response.status}` }
    let body: { model?: unknown; choices?: { finish_reason?: unknown; message?: { content?: unknown; refusal?: unknown } }[] } | null
    try {
      const text = await readBoundedText(response, MAX_CHAT_BYTES)
      if (text === null) return { status: 'failed', reason: 'response_too_large' }
      body = JSON.parse(text)
    } catch {
      return { status: 'failed', reason: 'empty' }
    }
    const choice = body?.choices?.[0]
    if (!choice) return { status: 'failed', reason: 'empty' }
    if (choice.finish_reason === 'content_filter' || (typeof choice.message?.refusal === 'string' && choice.message.refusal)) return { status: 'refused', reason: 'refusal' }
    if (choice.finish_reason === 'length') return { status: 'failed', reason: 'max_tokens' }
    if (typeof choice.message?.content !== 'string') return { status: 'failed', reason: 'empty' }
    const checked = checkAiText(choice.message.content, question)
    if (typeof checked === 'string') return { status: 'rejected', reason: checked }
    const served = typeof body?.model === 'string' && /^[A-Za-z0-9][A-Za-z0-9./:_-]{0,79}$/.test(body.model) ? body.model : model
    return { status: 'ok', model: served, prompt_version: AI_PROMPT_VERSION, ...checked }
  }
}

/** Reads AI_BASE_URL / AI_API_KEY / AI_MODEL; returns no explainer when they are not set. */
export function explainerFromEnv(env: (name: string) => string | undefined): Explainer | undefined {
  const baseUrl = env('AI_BASE_URL'), apiKey = env('AI_API_KEY')
  if (!baseUrl || !apiKey) return undefined
  const url = new URL(baseUrl)
  if (url.protocol !== 'https:' && !(url.protocol === 'http:' && ['localhost', '127.0.0.1', 'host.docker.internal'].includes(url.hostname))) throw new Error('AI_BASE_URL must be HTTPS or a local address')
  return createChatExplainer({ baseUrl, apiKey, model: env('AI_MODEL') || DEFAULT_AI_MODEL })
}
