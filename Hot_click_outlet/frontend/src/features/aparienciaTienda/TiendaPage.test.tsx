import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { I18nextProvider } from 'react-i18next'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import i18n from '@/i18n'

const mocks = vi.hoisted(() => {
  const tenant = {
    empresaSlug: 'mi-tienda',
    estadoEmpresa: 'ACTIVO' as string | null,
    visibilidadPublica: false as boolean | null,
    ocultaPorPlataforma: false,
    estadoPlan: 'ACTIVO',
    setEmpresaStatus: vi.fn(),
  }
  return {
    tenant,
    setVisibilidad: vi.fn(),
    toast: vi.fn(),
    invalidateQueries: vi.fn(),
    puedeVisibilidad: true,
  }
})

vi.mock('@/store/tenantStore', () => {
  const hook = (sel: (s: typeof mocks.tenant) => unknown) => sel(mocks.tenant)
  hook.getState = () => mocks.tenant
  return { default: hook }
})

vi.mock('@/store/authStore', () => {
  const hook = (sel: (s: { empresaSlug: string }) => unknown) => sel({ empresaSlug: mocks.tenant.empresaSlug })
  hook.getState = () => ({ empresaSlug: mocks.tenant.empresaSlug })
  return { default: hook }
})

vi.mock('@/services/empresaService', () => ({
  empresaService: { setVisibilidad: mocks.setVisibilidad },
}))

vi.mock('@/components/ui/Toast', () => ({
  useToast: () => mocks.toast,
}))

vi.mock('@tanstack/react-query', () => ({
  useQueryClient: () => ({ invalidateQueries: mocks.invalidateQueries }),
}))

vi.mock('@/config/featureFlags', () => ({ temasTiendaActivo: () => false }))
vi.mock('@/utils/capacidades', () => ({
  usePuedeSegmento: () => () => true,
  usePuede: () => mocks.puedeVisibilidad,
}))
vi.mock('@/prototipo/compartido/DatosNegocioPage', () => ({ DatosNegocioPage: () => null }))
vi.mock('@/prototipo/compartido/PerfilPage', () => ({ PerfilPage: () => null }))
vi.mock('./AparienciaTiendaPage', () => ({ default: () => null }))
vi.mock('@/components/ui/BarraPestanas', () => ({ default: () => null }))

import TiendaPage from './TiendaPage'
import { cambiarVisibilidadPublica, fijarVisibilidadPublica } from './visibilidadPublica'

function html(): string {
  return renderToStaticMarkup(createElement(I18nextProvider, { i18n }, createElement(TiendaPage)))
}

vi.mock('react-router-dom', () => ({
  useLocation: () => ({ pathname: '/admin/apariencia' }),
  useSearchParams: () => [new URLSearchParams(), vi.fn()],
}))

beforeEach(async () => {
  Object.assign(mocks.tenant, { estadoEmpresa: 'ACTIVO', visibilidadPublica: false, ocultaPorPlataforma: false, estadoPlan: 'ACTIVO' })
  mocks.tenant.setEmpresaStatus.mockReset()
  mocks.setVisibilidad.mockReset()
  mocks.toast.mockReset()
  mocks.puedeVisibilidad = true
  await i18n.changeLanguage('es')
})

describe('TiendaPage: visibilidad pública del negocio', () => {
  it('un negocio activo y oculto ve el aviso y el botón para publicar', () => {
    const out = html()
    expect(out).toContain('data-testid="visibilidad-publica"')
    expect(out).toContain('Tu tienda está oculta del catálogo público')
    expect(out).toContain('Publicar tienda en el catálogo')
    expect(out).toContain('min-h-11')
    expect(out).not.toContain('Pausar tienda en el catálogo')
  })

  it('un negocio activo y visible ve el botón secundario para pausar', () => {
    mocks.tenant.visibilidadPublica = true
    const out = html()
    expect(out).toContain('Pausar tienda en el catálogo')
    expect(out).toContain('min-h-11')
    expect(out).not.toContain('Publicar tienda en el catálogo')
  })

  it.each(['RECHAZADO', 'PENDIENTE_APROBACION', 'SUSPENDIDO'])('no muestra el control si el negocio está %s', (estado) => {
    mocks.tenant.estadoEmpresa = estado
    const out = html()
    expect(out).not.toContain('visibilidad-publica')
    expect(out).not.toContain('Publicar tienda en el catálogo')
    expect(out).not.toContain('Pausar tienda en el catálogo')
  })

  it('sin membresía paga no ofrece publicar', () => {
    mocks.tenant.estadoPlan = 'REQUIERE_MEMBRESIA'
    expect(html()).not.toContain('Publicar tienda en el catálogo')
  })

  it('no muestra el control si la tienda está oculta por la plataforma', () => {
    mocks.tenant.ocultaPorPlataforma = true
    const out = html()
    expect(out).not.toContain('visibilidad-publica')
    expect(out).not.toContain('Publicar tienda en el catálogo')
  })

  it('no muestra el control sin la capacidad visibilidad', () => {
    mocks.puedeVisibilidad = false
    const out = html()
    expect(out).not.toContain('visibilidad-publica')
    expect(out).not.toContain('Publicar tienda en el catálogo')
    expect(out).not.toContain('Pausar tienda en el catálogo')
  })

  it('al publicar llama al endpoint con true y actualiza el store', async () => {
    mocks.setVisibilidad.mockResolvedValueOnce({ data: {} })
    await fijarVisibilidadPublica(true)
    expect(mocks.setVisibilidad).toHaveBeenCalledWith(true)
    expect(mocks.tenant.setEmpresaStatus).toHaveBeenCalledWith({ estadoEmpresa: 'ACTIVO', visibilidadPublica: true })
  })

  it('al pausar llama al endpoint con false y actualiza el store', async () => {
    mocks.setVisibilidad.mockResolvedValueOnce({ data: {} })
    await fijarVisibilidadPublica(false)
    expect(mocks.setVisibilidad).toHaveBeenCalledWith(false)
    expect(mocks.tenant.setEmpresaStatus).toHaveBeenCalledWith({ estadoEmpresa: 'ACTIVO', visibilidadPublica: false })
  })

  it('conserva el estado de la empresa que ya tenía el store', async () => {
    mocks.tenant.estadoEmpresa = 'PENDIENTE_APROBACION'
    mocks.setVisibilidad.mockResolvedValueOnce({ data: {} })
    await fijarVisibilidadPublica(true)
    expect(mocks.tenant.setEmpresaStatus).toHaveBeenCalledWith({ estadoEmpresa: 'PENDIENTE_APROBACION', visibilidadPublica: true })
  })

  it('el handler avisa éxito y apaga el indicador al terminar', async () => {
    mocks.setVisibilidad.mockResolvedValueOnce({ data: {} })
    const toast = vi.fn()
    const setCambiando = vi.fn()
    const enCurso = { current: false }
    await cambiarVisibilidadPublica(true, { enCurso, setCambiando, toast, t: (clave) => clave })
    expect(toast).toHaveBeenCalledWith({ message: 'aparienciaTienda.visibilidadPublica.publicada', type: 'success' })
    expect(setCambiando.mock.calls).toEqual([[true], [false]])
    expect(enCurso.current).toBe(false)
  })

  it('el handler avisa error y apaga el indicador si el endpoint falla', async () => {
    mocks.setVisibilidad.mockRejectedValueOnce({ response: { data: { message: 'No permitido' } } })
    const toast = vi.fn()
    const setCambiando = vi.fn()
    const enCurso = { current: false }
    await cambiarVisibilidadPublica(true, { enCurso, setCambiando, toast, t: (clave) => clave })
    expect(toast).toHaveBeenCalledWith({ message: 'No permitido', type: 'error' })
    expect(setCambiando.mock.calls).toEqual([[true], [false]])
    expect(enCurso.current).toBe(false)
  })

  it('el handler bloquea un segundo cambio mientras el primero sigue en curso', async () => {
    let resolver: (valor: unknown) => void = () => {}
    mocks.setVisibilidad.mockReturnValueOnce(new Promise((r) => { resolver = r }))
    const toast = vi.fn()
    const setCambiando = vi.fn()
    const enCurso = { current: false }
    const deps = { enCurso, setCambiando, toast, t: (clave: string) => clave }
    const primero = cambiarVisibilidadPublica(true, deps)
    expect(setCambiando.mock.calls).toEqual([[true]])
    const segundo = cambiarVisibilidadPublica(true, deps)
    expect(mocks.setVisibilidad).toHaveBeenCalledTimes(1)
    expect(setCambiando.mock.calls).toEqual([[true]])
    resolver({ data: {} })
    await Promise.all([primero, segundo])
    expect(mocks.setVisibilidad).toHaveBeenCalledTimes(1)
    expect(toast).toHaveBeenCalledTimes(1)
    expect(setCambiando.mock.calls).toEqual([[true], [false]])
    expect(enCurso.current).toBe(false)
  })

  it('si el endpoint falla no actualiza el store y propaga el error', async () => {
    mocks.setVisibilidad.mockRejectedValueOnce(new Error('boom'))
    await expect(fijarVisibilidadPublica(true)).rejects.toThrow('boom')
    expect(mocks.tenant.setEmpresaStatus).not.toHaveBeenCalled()
  })
})
