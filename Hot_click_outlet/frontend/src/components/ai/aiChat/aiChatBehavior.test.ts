import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { storageEnMemoria } from '@/test-utils/storageEnMemoria'
import { tarroCookies } from '@/test-utils/tarroCookies'
import { consentDesdeCategorias, setCookieConsent } from '@/utils/cookieConsent'
import { readAiBehavior, trackAiPage } from './aiChatBehavior'

let doc: ReturnType<typeof tarroCookies>

beforeEach(() => {
  doc = tarroCookies()
  vi.stubGlobal('document', doc)
  vi.stubGlobal('localStorage', storageEnMemoria())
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
