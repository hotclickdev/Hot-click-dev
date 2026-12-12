import { beforeEach, describe, expect, it, vi } from 'vitest'

const getMock = vi.fn()
vi.mock('@/services/api', () => ({
  default: { get: (...args: unknown[]) => getMock(...args) },
}))

import useTenantStore from '@/store/tenantStore'
import useAuthStore from '@/store/authStore'

/** QA C-17: el CAJERO («Solo caja») recibía un 403 de fondo en `GET /api/tenant/info` en cada pantalla de la caja. */
describe('tenantStore: el cajero no pide /tenant/info', () => {
  beforeEach(() => {
    getMock.mockReset()
    useTenantStore.getState().clear()
  })

  it('con rol de UI CAJERO no llama al servidor y queda cargado sin error', async () => {
    useAuthStore.setState({ userRole: 'CAJERO' })
    await useTenantStore.getState().loadTenantInfo()
    expect(getMock).not.toHaveBeenCalled()
    const estado = useTenantStore.getState()
    expect(estado.loaded).toBe(true)
    expect(estado.loadError).toBe(false)
    expect(estado.loading).toBe(false)
  })

  it('el dueño (EMPRENDEDOR) sí lo pide', async () => {
    useAuthStore.setState({ userRole: 'EMPRENDEDOR' })
    getMock.mockResolvedValueOnce({ data: { planNombre: 'PYME', features: { pos: true } } })
    await useTenantStore.getState().loadTenantInfo()
    expect(getMock).toHaveBeenCalledWith('/tenant/info')
    expect(useTenantStore.getState().planNombre).toBe('PYME')
  })
})
