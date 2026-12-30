import { createElement, type ReactNode } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router-dom'
import { beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('react-i18next', () => ({ useTranslation: () => ({ t: (k: string) => k }) }))

const estado = vi.hoisted(() => ({ impersonando: true, impersonacionModo: 'ESCRITURA' as string | null }))
vi.mock('@/store/authStore', () => ({
  default: (selector: (s: typeof estado) => unknown) => selector(estado),
}))
vi.mock('@/store/tenantStore', () => ({
  default: (selector: (s: { loaded: boolean; loadError: boolean; maxUsuarios: number }) => unknown) =>
    selector({ loaded: true, loadError: false, maxUsuarios: 5 }),
}))
vi.mock('../compartido/SellerPlanContext', () => ({ useSellerRuta: () => (s = '') => `/pyme/${s}` }))
vi.mock('@/components/ui/Toast', () => ({ useToast: () => () => {} }))
vi.mock('../compartido/motion/EntradaPagina', () => ({
  default: ({ children }: { children: ReactNode }) => createElement('div', null, children),
}))
vi.mock('../compartido/ListadoFeedback', () => ({
  default: ({ children }: { children: ReactNode }) => createElement('div', null, children),
}))
vi.mock('../compartido/motion/ListaStagger', () => ({
  ListaStagger: ({ children }: { children: ReactNode }) => createElement('div', null, children),
  ItemListaStagger: ({ children }: { children: ReactNode }) => createElement('div', null, children),
}))

const servicio = vi.hoisted(() => ({
  getAll: vi.fn(),
  invitacionesPendientes: vi.fn(),
  eliminar: vi.fn(),
  cambiarRol: vi.fn(),
  invitarComoSoporte: vi.fn(),
  invitar: vi.fn(),
  reenviarInvitacion: vi.fn(),
  revocarInvitacion: vi.fn(),
}))
vi.mock('@/services/equipoService', () => ({ equipoService: servicio }))

import EquipoPage, { cargarDatosEquipo } from './EquipoPage'

beforeEach(() => {
  Object.assign(estado, { impersonando: true, impersonacionModo: 'ESCRITURA' })
  servicio.getAll.mockReset()
  servicio.invitacionesPendientes.mockReset()
})

describe('EquipoPage en modo soporte', () => {
  it('no llama a invitacionesPendientes y deja pendientes sin error tras cargar', async () => {
    servicio.getAll.mockResolvedValue({ data: [] })
    servicio.invitacionesPendientes.mockRejectedValue(new Error('403'))
    const datos = await cargarDatosEquipo(true)
    expect(servicio.invitacionesPendientes).not.toHaveBeenCalled()
    expect(datos).toEqual({ error: false, miembros: [], errorPendientes: false, invitaciones: [] })
  })

  it('fuera de soporte sí consulta pendientes y avisa si fallan', async () => {
    servicio.getAll.mockResolvedValue({ data: [{ id: 1, estado: 1, rolEnEmpresa: 'PROPIETARIO' }] })
    servicio.invitacionesPendientes.mockRejectedValue(new Error('500'))
    const datos = await cargarDatosEquipo(false)
    expect(servicio.invitacionesPendientes).toHaveBeenCalledOnce()
    expect(datos.error).toBe(false)
    expect(datos.errorPendientes).toBe(true)
  })

  it('con miembros vacío muestra EquipoInvitarSoporte y no alerta de pendientes', () => {
    const html = renderToStaticMarkup(createElement(MemoryRouter, null, createElement(EquipoPage)))
    expect(html).toContain('equipoPanel.soporteInvitar')
    expect(html).not.toContain('equipoPanel.errorPendientes')
  })
})
