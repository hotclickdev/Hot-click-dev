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
    setEmpresaStatus: vi.fn(),
  }
  return {
    tenant,
    setVisibilidad: vi.fn(),
    toast: vi.fn(),
    invalidateQueries: vi.fn(),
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
vi.mock('@/utils/capacidades', () => ({ usePuedeSegmento: () => () => true }))
vi.mock('@/prototipo/compartido/DatosNegocioPage', () => ({ DatosNegocioPage: () => null }))
vi.mock('@/prototipo/compartido/PerfilPage', () => ({ PerfilPage: () => null }))
vi.mock('./AparienciaTiendaPage', () => ({ default: () => null }))
vi.mock('@/components/ui/BarraPestanas', () => ({ default: () => null }))

import TiendaPage, { fijarVisibilidadPublica } from './TiendaPage'

function html(): string {
  return renderToStaticMarkup(createElement(I18nextProvider, { i18n }, createElement(TiendaPage)))
}

vi.mock('react-router-dom', () => ({
  useLocation: () => ({ pathname: '/admin/apariencia' }),
  useSearchParams: () => [new URLSearchParams(), vi.fn()],
}))

beforeEach(async () => {
  Object.assign(mocks.tenant, { estadoEmpresa: 'ACTIVO', visibilidadPublica: false, ocultaPorPlataforma: false })
  mocks.tenant.setEmpresaStatus.mockReset()
  mocks.setVisibilidad.mockReset()
  mocks.toast.mockReset()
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

  it('no muestra el control si la tienda está oculta por la plataforma', () => {
    mocks.tenant.ocultaPorPlataforma = true
    const out = html()
    expect(out).not.toContain('visibilidad-publica')
    expect(out).not.toContain('Publicar tienda en el catálogo')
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

  it('si el endpoint falla no actualiza el store y propaga el error', async () => {
    mocks.setVisibilidad.mockRejectedValueOnce(new Error('boom'))
    await expect(fijarVisibilidadPublica(true)).rejects.toThrow('boom')
    expect(mocks.tenant.setEmpresaStatus).not.toHaveBeenCalled()
  })
})
