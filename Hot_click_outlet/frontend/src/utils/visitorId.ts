import { hayConsentimientoAnalitica } from '@/utils/rastreoAnalitica'

const COOKIE_NAME = 'hotclick_visitor_id'
const COOKIE_DAYS = 365

function getCookie(name: string) {
  const match = document.cookie.match(new RegExp(`(?:^|; )${name}=([^;]*)`))
  return match ? decodeURIComponent(match[1]) : null
}

function setCookie(name: string, value: string, days: number) {
  const expires = new Date(Date.now() + days * 864e5).toUTCString()
  const secure = globalThis.location?.protocol === 'https:' ? '; Secure' : ''
  document.cookie = `${name}=${encodeURIComponent(value)}; expires=${expires}; path=/; SameSite=Lax${secure}`
}

function generateUUID() {
  if (typeof crypto !== 'undefined' && crypto.randomUUID) {
    return crypto.randomUUID()
  }
  const bytes = new Uint8Array(16)
  crypto.getRandomValues(bytes)
  bytes[6] = (bytes[6] & 0x0f) | 0x40
  bytes[8] = (bytes[8] & 0x3f) | 0x80
  return [...bytes].map((b, i) =>
    ([4,6,8,10].includes(i) ? '-' : '') + b.toString(16).padStart(2, '0')
  ).join('')
}

/**
 * Lee la cookie hotclick_visitor_id.
 * Si no existe, genera un UUID v4 y la persiste por 365 días.
 * Sin consentimiento de análisis no crea ni devuelve nada (null).
 */
export function getOrCreateVisitorId(): string | null {
  if (!hayConsentimientoAnalitica()) return null
  let id = getCookie(COOKIE_NAME)
  if (!id) {
    id = generateUUID()
    setCookie(COOKIE_NAME, id, COOKIE_DAYS)
  }
  return id
}
