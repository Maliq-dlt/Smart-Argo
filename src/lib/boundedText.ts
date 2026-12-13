/** Stop at the decoded stream byte budget, even without Content-Length or with compression. */
export async function readBoundedText(message: Request | Response, limit: number): Promise<string | null> {
  const reader = message.body?.getReader()
  if (!reader) return ''
  const decoder = new TextDecoder()
  let bytes = 0
  let text = ''
  try {
    while (true) {
      const part = await reader.read()
      if (part.done) return text + decoder.decode()
      bytes += part.value.byteLength
      if (bytes > limit) {
        await reader.cancel().catch(() => {})
        return null
      }
      text += decoder.decode(part.value, { stream: true })
    }
  } finally {
    reader.releaseLock()
  }
}
