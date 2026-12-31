import { describe, expect, it, vi } from 'vitest'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import type { ParadaAdmin } from '@/features/repartidor/rutasReparto'

vi.mock('react-i18next', () => ({ useTranslation: () => ({ t: (k: string) => k }) }))
vi.mock('@/services/api', () => ({ default: { get: vi.fn(), post: vi.fn(), put: vi.fn() } }))
vi.mock('@/services/orderService', () => ({ orderService: { getAll: vi.fn() } }))
const { EfectivoParada } = await import('./RutasReparto')

const BOTON = 'rutasRepartoAdmin.confirmarEfectivo.boton'
const AYUDA = 'rutasRepartoAdmin.confirmarEfectivo.ayuda'
const ETIQUETA = 'rutasRepartoAdmin.confirmarEfectivo.confirmado'

function html(parada: Partial<ParadaAdmin>): string {
  const p: ParadaAdmin = { pedidoId: 7, orden: 1, resultado: 'ENTREGADO', ...parada }
  return renderToStaticMarkup(createElement(EfectivoParada, { parada: p, alConfirmar: () => undefined }))
}

describe('Rutas de reparto: botón Confirmar efectivo recibido (S-043)', () => {
  it('entregada con efectivo sin confirmar muestra el botón y el texto de acreditación', () => {
    const h = html({ cobrarEfectivo: 15000, efectivoConfirmado: false })
    expect(h).toContain(BOTON)
    expect(h).toContain(AYUDA)
    expect(h).not.toContain(ETIQUETA)
  })

  it('con efectivoConfirmado ausente también muestra el botón', () => {
    expect(html({ cobrarEfectivo: 15000 })).toContain(BOTON)
  })

  it('efectivo ya confirmado muestra la etiqueta y no el botón', () => {
    const h = html({ cobrarEfectivo: 15000, efectivoConfirmado: true })
    expect(h).toContain(ETIQUETA)
    expect(h).not.toContain(BOTON)
  })

  it('sin efectivo a cobrar, sin el campo o sin entregar no muestra nada', () => {
    expect(html({ cobrarEfectivo: 0 })).toBe('')
    expect(html({})).toBe('')
    expect(html({ resultado: 'PENDIENTE', cobrarEfectivo: 15000 })).toBe('')
    expect(html({ resultado: 'NO_ENTREGADO', cobrarEfectivo: 15000 })).toBe('')
  })
})
