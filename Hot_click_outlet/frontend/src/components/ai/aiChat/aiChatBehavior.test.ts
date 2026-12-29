import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { consentDesdeCategorias, setCookieConsent } from '@/utils/cookieConsent'
import { readAiBehavior, trackAiPage } from './aiChatBehavior'

function tarroCookies() {
  const jar = new Map<string, string>()
  const attrs = new Map<string, string>()
  return {
    jar,
    attrs,
    get cookie() { return [...jar].map(([k, v]) => `${k}=${v}`).join('; ') },
    set cookie(linea: string) {
      const [par, ...resto] = linea.split(';')
      const i = par.indexOf('=')
      const nombre = par.slice(0, i).trim()
      if (resto.some((a) => /^\s*max-age=0\s*$/i.test(a))) jar.delete(nombre)
      else jar.set(nombre, par.slice(i + 1))
      attrs.set(nombre, resto.map((a) => a.trim().toLowerCase()).join('; '))
    },
  }
}

let doc: ReturnType<typeof tarroCookies>

beforeEach(() => {
  doc = tarroCookies()
  vi.stubGlobal('document', doc)
  vi.stubGlobal('localStorage', (() => { const m = new Map<string, string>(); return {
    getItem: (k: string) => m.get(k) ?? null, setItem: (k: string, v: string) => { m.set(k, String(v)) }, removeItem: (k: string) => { m.delete(k) },
  } })())
  setCookieConsent(consentDesdeCategorias(true, false))
})

afterEach(() => { vi.unstubAllGlobals() })

describe('cookie hc_ai_beh', () => {
  it('bajo https: escribe con Secure y SameSite=Lax', () => {
    vi.stubGlobal('location', { protocol: 'https:' })
    trackAiPage('home')
    expect(readAiBehavior().h).toBe(1)
    expect(doc.jar.has('hc_ai_beh')).toBe(true)
    const a = doc.attrs.get('hc_ai_beh') ?? ''
    expect(a).toContain('secure')
    expect(a).toContain('samesite=lax')
  })

  it('bajo http: escribe sin Secure', () => {
    vi.stubGlobal('location', { protocol: 'http:' })
    trackAiPage('catalogo')
    expect(readAiBehavior().c).toBe(1)
    const a = doc.attrs.get('hc_ai_beh') ?? ''
    expect(a).not.toContain('secure')
    expect(a).toContain('samesite=lax')
  })

  it('sin consentimiento no escribe', () => {
    setCookieConsent(consentDesdeCategorias(false, false))
    vi.stubGlobal('location', { protocol: 'https:' })
    trackAiPage('home')
    expect(doc.jar.has('hc_ai_beh')).toBe(false)
  })
})
