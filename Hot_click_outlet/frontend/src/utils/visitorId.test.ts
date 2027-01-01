import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { storageEnMemoria } from '@/test-utils/storageEnMemoria'
import { tarroCookies } from '@/test-utils/tarroCookies'
import { consentDesdeCategorias, setCookieConsent } from './cookieConsent'
import { getOrCreateVisitorId } from './visitorId'

let doc: ReturnType<typeof tarroCookies>

beforeEach(() => {
  doc = tarroCookies()
  vi.stubGlobal('document', doc)
  vi.stubGlobal('localStorage', storageEnMemoria())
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
