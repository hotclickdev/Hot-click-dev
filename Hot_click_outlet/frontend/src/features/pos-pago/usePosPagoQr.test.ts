import { describe, expect, it, vi } from 'vitest'

vi.mock('@/services/posService', () => ({ posService: {} }))

import { vistaDesdeQuery } from './usePosPagoQr'
import { hayReembolsoPendiente } from '@/pages/admin/pos/posHelpers'

describe('vistaDesdeQuery (M3 PR 927)', () => {
  it('?resultado=exito sin PAGADO del servidor solo muestra «Confirmando», nunca «Pago recibido»', () => {
    expect(vistaDesdeQuery('exito', 'PENDIENTE')).toBe('exito')
    expect(vistaDesdeQuery('exito', undefined)).toBe('exito')
  })

  it('PAGADO del servidor gana aunque la URL diga cancelado o exito', () => {
    expect(vistaDesdeQuery('exito', 'PAGADO')).toBe('pagado')
    expect(vistaDesdeQuery('cancelado', 'PAGADO')).toBe('pagado')
    expect(vistaDesdeQuery(null, 'PAGADO')).toBe('pagado')
  })

  it('sin query ni PAGADO no decide la vista', () => {
    expect(vistaDesdeQuery(null, 'PENDIENTE')).toBeNull()
    expect(vistaDesdeQuery('cancelado', 'PENDIENTE')).toBe('cancelado')
  })
})

describe('hayReembolsoPendiente (M1 PR 927)', () => {
  it('se ve en caja con la bandera o con el estado REEMBOLSO_PENDIENTE', () => {
    expect(hayReembolsoPendiente({ estado: 'CANCELADO', reembolsoPendiente: true })).toBe(true)
    expect(hayReembolsoPendiente({ estado: 'REEMBOLSO_PENDIENTE' })).toBe(true)
    expect(hayReembolsoPendiente({ estado: 'PENDIENTE' })).toBe(false)
    expect(hayReembolsoPendiente(undefined)).toBe(false)
  })
})
