import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import i18n from '@/i18n'
import { empresaService } from '@/services/empresaService'
import PublicarTiendaSeccion from './PublicarTiendaSeccion'
import { cambiarPublicacion, puedeCambiarPublicacion } from './publicarTienda'

// En SSR zustand lee el estado inicial: se simula el store para poder pintar cada estado de la cuenta.
const tenant = vi.hoisted(() => ({
  estadoEmpresa: 'ACTIVO' as string | null,
  visibilidadPublica: false as boolean | null,
  setEmpresaStatus: vi.fn(),
}))
vi.mock('@/store/tenantStore', () => {
  const hook = (sel: (s: typeof tenant) => unknown) => sel(tenant)
  hook.getState = () => tenant
  return { default: hook }
})
vi.mock('@/components/ui/Toast', () => ({ useToast: () => () => undefined }))

const html = () => renderToStaticMarkup(createElement(PublicarTiendaSeccion))
const APAGADAS = ['PENDIENTE_APROBACION', 'SUSPENDIDO', 'INACTIVO', 'RECHAZADO', null]

beforeEach(async () => {
  tenant.estadoEmpresa = 'ACTIVO'
  tenant.visibilidadPublica = false
  tenant.setEmpresaStatus.mockClear()
  await i18n.changeLanguage('es')
})
afterEach(() => { vi.restoreAllMocks() })

describe('E2E-VIS-01: publicar o pausar la tienda desde el panel', () => {
  it('con la tienda pausada muestra el interruptor apagado', () => {
    const out = html()
    expect(out).toContain('role="switch"')
    expect(out).toContain('aria-checked="false"')
    expect(out).toContain('aria-label="Publicar mi tienda"')
    expect(out).toContain('Los compradores no ven tu tienda')
  })

  it('con la tienda publicada lo muestra encendido', () => {
    tenant.visibilidadPublica = true
    expect(html()).toContain('aria-checked="true"')
  })

  it.each(APAGADAS)('cuenta en estado %s: no ofrece publicar', (estado) => {
    tenant.estadoEmpresa = estado
    expect(html()).toBe('')
  })

  it('mientras no llega el perfil no muestra nada', () => {
    tenant.visibilidadPublica = null
    expect(html()).toBe('')
  })

  it('solo el dueño y el ADMIN de equipo pueden cambiarla', () => {
    const con = (rolEquipo: string | null) =>
      puedeCambiarPublicacion({ estadoEmpresa: 'ACTIVO', visibilidadPublica: false, rolEquipo })
    expect([null, 'PROPIETARIO', 'ADMIN'].map(con)).toEqual([true, true, true])
    expect(['EDITOR', 'LECTOR', 'CAJERO'].map(con)).toEqual([false, false, false])
  })

  it.each([
    ['desenvuelta', { visibilidadPublica: true, estadoEmpresa: 'ACTIVO' }],
    ['con sobre', { success: true, data: { visibilidadPublica: true, estadoEmpresa: 'ACTIVO' } }],
  ])('publica y guarda lo que respondió el servidor (respuesta %s)', async (_nombre, data) => {
    const put = vi.spyOn(empresaService, 'setVisibilidad').mockResolvedValue({ data } as never)
    await expect(cambiarPublicacion(true)).resolves.toBe(true)
    expect(put).toHaveBeenCalledWith(true)
    expect(tenant.setEmpresaStatus).toHaveBeenCalledWith({ estadoEmpresa: 'ACTIVO', visibilidadPublica: true })
  })

  it('si el servidor lo rechaza (sanción o impago), el estado no cambia', async () => {
    vi.spyOn(empresaService, 'setVisibilidad').mockRejectedValue(new Error('PRUEBA QA'))
    await expect(cambiarPublicacion(true)).rejects.toThrow('PRUEBA QA')
    expect(tenant.setEmpresaStatus).not.toHaveBeenCalled()
  })
})
