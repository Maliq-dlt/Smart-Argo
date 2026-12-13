import { useEffect, useRef, useState } from 'react'
import { assistantTopic } from '../../lib/assistantTopic'
import { askSensor, weatherReply } from '../../lib/potAssistant'
import type { ProductAccountClient } from '../../lib/productAccountClient'
import { PaperPlaneTilt, X } from '@phosphor-icons/react'
import {
  ASSISTANT_SUGGESTIONS,
  answerAssistant,
  potFactsFromPot,
  summaryLine,
  type Speaker,
  type TanePot,
} from '../../lib/taneDomain'
import { Dialog, DialogContent, DialogDescription, DialogTitle } from '../ui/dialog'
import { Nagi, Ritsu } from './Mascots'
import { useReducedMotion } from '../../lib/taneHooks'

interface ChatMessage {
  id: number
  mine: boolean
  text: string
}

/** 3-dot calm sine-wave typing indicator via rAF (zero CSS infinite animations, zero blink). */
function TypingDots() {
  const still = useReducedMotion()
  const [phase, setPhase] = useState(0)

  useEffect(() => {
    if (still) return
    const t0 = performance.now()
    let raf = 0
    const tick = (now: number) => {
      setPhase(((now - t0) / 1000) * 3.8)
      raf = requestAnimationFrame(tick)
    }
    raf = requestAnimationFrame(tick)
    return () => cancelAnimationFrame(raf)
  }, [still])

  return (
    <span style={{ display: 'inline-flex', alignItems: 'center', gap: 5, height: 18 }} aria-label="Mengetik jawaban">
      {[0, 1, 2].map(i => {
        const wave = still ? 0.5 : 0.5 + 0.5 * Math.sin(phase - i * 0.85)
        return (
          <span
            key={i}
            style={{
              width: 6,
              height: 6,
              borderRadius: '50%',
              background: 'var(--t-secondary)',
              opacity: 0.35 + wave * 0.65,
              transform: still ? undefined : `translate3d(0, ${-wave * 2.5}px, 0)`,
            }}
          />
        )
      })}
    </span>
  )
}

/**
 * 1:1 port of android/app/src/main/java/id/smartagro/app/Assistant.kt (AskSheet):
 * "Tanya Nagi" or "Tanya Ritsu" grounded directly in the active pot's real facts.
 */
export default function AssistantSheet({
  open,
  onOpenChange,
  speaker,
  pot,
  initialQuestion,
  server,
}: {
  server: ProductAccountClient | null
  open: boolean
  onOpenChange: (open: boolean) => void
  speaker: Speaker
  pot: TanePot | null
  initialQuestion?: string | null
}) {
  const [messages, setMessages] = useState<ChatMessage[]>([])
  const [draft, setDraft] = useState('')
  const [thinking, setThinking] = useState(false)
  const listRef = useRef<HTMLDivElement>(null)
  const msgIdRef = useRef(1)
  const timerRef = useRef<number | null>(null)
  const busy = useRef(false)
  const generation = useRef(0)

  const facts = pot ? potFactsFromPot(pot) : null
  const speakerName = speaker === 'nagi' ? 'Nagi' : 'Ritsu'

  const sendQuestion = async (question: string) => {
    const clean = question.trim()
    if (!clean || busy.current || !open) return
    busy.current = true
    if (timerRef.current) clearTimeout(timerRef.current)
    const request = ++generation.current
    const current = () => generation.current === request
    const userId = ++msgIdRef.current
    setMessages(prev => [...prev, { id: userId, mine: true, text: clean }])
    setDraft('')
    setThinking(true)
    const topic = assistantTopic(clean)
    let reply: string
    try {
      if (!pot || !facts) reply = 'Pilih satu pot untuk melihat bacaannya.'
      else if (!topic) reply = 'Aku hanya bisa membahas perawatan pot ini. Coba tanyakan soal air, suhu, pH, pertumbuhan, atau cuaca.'
      else if (topic === 'weather') reply = pot.demo
        ? `Latihan · Cuaca contoh untuk pot ini ${pot.weather ?? 'belum tersedia'}.`
        : weatherReply(pot.forecast)
      else if (server && !pot.demo && pot.unitId) {
        reply = await askSensor(server, pot.unitId, topic, current)
          ?? 'Belum ada jawaban terverifikasi. Periksa penempatan sensor pada pot ini.'
      } else if (pot.demo || !server) reply = `Lokal · ${answerAssistant(clean, facts)}`
      else reply = 'Hubungkan satu unit sensor ke pot ini untuk meminta penjelasan AI.'
    } catch {
      reply = 'Penjelasan belum tersedia. Coba lagi nanti. Bacaan pot tetap bisa dilihat di rincian.'
    } finally {
      if (current()) {
        busy.current = false
        setThinking(false)
      }
    }
    if (!current()) return
    const id = ++msgIdRef.current
    setMessages(prev => [...prev, { id, mine: false, text: reply }])
  }

  /* Reset opening greeting cleanly whenever sheet opens for a pot/speaker */
  useEffect(() => {
    if (!open) {
      if (timerRef.current) clearTimeout(timerRef.current)
      setThinking(false)
      return
    }
    const opening = facts
      ? speaker === 'nagi'
        ? `Halo! ${summaryLine(facts)} Mau tanya soal siram, suhu, pH, atau tahap tumbuhnya?`
        : `Halo, aku Ritsu. Aku membaca sensor ${facts.name}. ${summaryLine(facts)}`
      : `Halo, aku ${speakerName}. Tambahkan atau pilih pot dulu supaya aku bisa membacakan kondisinya.`

    setMessages([{ id: ++msgIdRef.current, mine: false, text: opening }])
    setDraft('')
    setThinking(false)

    if (initialQuestion?.trim()) {
      const q = initialQuestion.trim()
      timerRef.current = window.setTimeout(() => sendQuestion(q), 120)
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [open, speaker, pot?.id, initialQuestion])

  useEffect(() => {
    const el = listRef.current
    if (el) el.scrollTop = el.scrollHeight
  }, [messages, thinking])

  useEffect(() => () => {
    generation.current++
    if (timerRef.current) clearTimeout(timerRef.current)
  }, [])

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent showCloseButton={false} style={{ maxWidth: '30rem', borderRadius: '1.65rem', padding: '1.25rem' }}>
        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: '0.75rem' }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: '0.65rem' }}>
            <div style={{ width: 44, height: 44, borderRadius: '50%', background: 'var(--t-soft)', display: 'grid', placeItems: 'center', overflow: 'hidden', flex: 'none' }}>
              {speaker === 'nagi'
                ? <Nagi width={38} face={thinking ? 'focus' : 'happy'} />
                : <Ritsu width={30} face={thinking ? 'focus' : 'happy'} />}
            </div>
            <div>
              <DialogTitle className="tane-title3" style={{ margin: 0 }}>Tanya {speakerName}</DialogTitle>
              <DialogDescription className="tane-caption" style={{ margin: 0 }}>
                {pot ? pot.name : 'Asisten perawatan Tane'}
              </DialogDescription>
            </div>
          </div>
          <button type="button" className="icon-button" aria-label={`Tutup Tanya ${speakerName}`} onClick={() => onOpenChange(false)}>
            <X size={18} aria-hidden="true" />
          </button>
        </div>

        <div ref={listRef} className="tane-chat-list" role="log" aria-live="polite" style={{ marginTop: '0.65rem' }}>
          {messages.map(m => (
            <div key={m.id} className="tane-chat-row" data-mine={m.mine || undefined}>
              <div className="tane-chat-bubble">{m.text}</div>
            </div>
          ))}
          {thinking && (
            <div className="tane-chat-row">
              <div className="tane-chat-bubble"><TypingDots /></div>
            </div>
          )}
        </div>

        <div className="tane-chat-chips" style={{ marginTop: '0.5rem' }}>
          {ASSISTANT_SUGGESTIONS.map(q => (
            <button key={q} type="button" className="tane-chat-chip" disabled={thinking} onClick={() => sendQuestion(q)}>
              {q}
            </button>
          ))}
        </div>

        <form
          className="tane-chat-compose"
          style={{ marginTop: '0.65rem' }}
          onSubmit={e => { e.preventDefault(); sendQuestion(draft) }}
        >
          <input
            type="text"
            aria-label={`Tanya ${speakerName}`}
            placeholder={`Tulis pertanyaan untuk ${speakerName}…`}
            value={draft}
            disabled={thinking}
            maxLength={500}
            onChange={e => setDraft(e.target.value)}
            style={{ flex: 1, minWidth: 0, color: 'var(--t-ink)', fontSize: '0.94rem' }}
          />
          <button
            type="submit"
            className="tane-chat-send"
            disabled={thinking || !draft.trim()}
            aria-label="Kirim pertanyaan"
          >
            <PaperPlaneTilt size={16} weight="fill" aria-hidden="true" />
          </button>
        </form>

        <p className="tane-caption" style={{ margin: '0.55rem 0 0', textAlign: 'center' }}>
          {server && !pot?.demo
            ? 'AI hanya menerima topik dan ringkasan sensor. Cuaca dari Open-Meteo. Jangan tulis data pribadi.'
            : 'Jawaban lokal dari data pot ini. Tanpa koneksi AI.'}
        </p>
      </DialogContent>
    </Dialog>
  )
}
