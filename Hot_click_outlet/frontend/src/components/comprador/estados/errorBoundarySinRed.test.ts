import { afterEach, describe, expect, it, vi } from 'vitest'
import ErrorBoundaryComprador from './ErrorBoundaryComprador'

afterEach(() => vi.unstubAllGlobals())

describe('ErrorBoundaryComprador sin red (QA F1-004)', () => {
  it('un fallo de carga sin red se marca como sin conexión, no como fallo del servidor', () => {
    vi.stubGlobal('navigator', { onLine: false })
    expect(ErrorBoundaryComprador.getDerivedStateFromError(new TypeError('Failed to fetch dynamically imported module')).sinRed).toBe(true)
  })

  it('un error de render con red sigue siendo fallo del servidor', () => {
    vi.stubGlobal('navigator', { onLine: true })
    const estado = ErrorBoundaryComprador.getDerivedStateFromError(new Error('boom'))
    expect(estado.sinRed).toBe(false)
    expect(estado.referencia).toMatch(/^[0-9a-f]{8}$/)
  })
})
