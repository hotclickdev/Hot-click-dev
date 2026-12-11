import { beforeEach, describe, expect, it, vi } from 'vitest'

const getMock = vi.fn()
vi.mock('@/services/api', () => ({
  default: { get: (...args: unknown[]) => getMock(...args) },
}))

import useTenantStore from '@/store/tenantStore'

describe('tenantStore uso de productos (P1-7)', () => {
  beforeEach(() => {
    getMock.mockReset()
    useTenantStore.getState().clear()
  })

  it('usoCargado solo pasa a true cuando /tenant/uso responde', async () => {
    expect(useTenantStore.getState().usoCargado).toBe(false)
    getMock.mockResolvedValueOnce({ data: { productos: 3, usuarios: 1 } })
    await useTenantStore.getState().loadTenantUso()
    const s = useTenantStore.getState()
    expect(s.usoCargado).toBe(true)
    expect(s.usoProductos).toBe(3)
  })

  it('si /tenant/uso falla, no se da por cargado (el 0 inicial no se confunde con «0 productos»)', async () => {
    getMock.mockRejectedValueOnce(new Error('network'))
    await useTenantStore.getState().loadTenantUso()
    expect(useTenantStore.getState().usoCargado).toBe(false)
  })

  it('sin límites en /tenant/info el respaldo es el de Emprendedor: 1 persona y 5 productos', async () => {
    getMock.mockResolvedValueOnce({ data: { planNombre: 'EMPRENDEDOR' } })
    await useTenantStore.getState().loadTenantInfo()
    const s = useTenantStore.getState()
    expect(s.maxProductos).toBe(5)
    expect(s.maxUsuarios).toBe(1)
  })

  it('clear() vuelve usoCargado a false (cambio de negocio)', async () => {
    getMock.mockResolvedValueOnce({ data: { productos: 2 } })
    await useTenantStore.getState().loadTenantUso()
    useTenantStore.getState().clear()
    expect(useTenantStore.getState().usoCargado).toBe(false)
  })
})
