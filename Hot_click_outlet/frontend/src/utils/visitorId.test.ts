import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { consentDesdeCategorias, setCookieConsent } from './cookieConsent'
import { getOrCreateVisitorId } from './visitorId'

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
      if (resto.some((a) => /max-age=0|expires=Thu, 01 Jan 1970/i.test(a))) jar.delete(nombre)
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
})

afterEach(() => { vi.unstubAllGlobals() })

describe('cookie hotclick_visitor_id', () => {
  it('sin consentimiento no escribe', () => {
    vi.stubGlobal('location', { protocol: 'https:' })
    expect(getOrCreateVisitorId()).toBeNull()
    expect(doc.jar.has('hotclick_visitor_id')).toBe(false)
  })

  it('con consentimiento y https: escribe con Secure', () => {
    vi.stubGlobal('location', { protocol: 'https:' })
    setCookieConsent(consentDesdeCategorias(true, false))
    const id = getOrCreateVisitorId()
    expect(id).not.toBeNull()
    expect(doc.jar.has('hotclick_visitor_id')).toBe(true)
    const a = doc.attrs.get('hotclick_visitor_id') ?? ''
    expect(a).toContain('secure')
    expect(a).toContain('samesite=lax')
  })

  it('con consentimiento y http: escribe sin Secure', () => {
    vi.stubGlobal('location', { protocol: 'http:' })
    setCookieConsent(consentDesdeCategorias(true, false))
    const id = getOrCreateVisitorId()
    expect(id).not.toBeNull()
    const a = doc.attrs.get('hotclick_visitor_id') ?? ''
    expect(a).not.toContain('secure')
    expect(a).toContain('samesite=lax')
  })
})
