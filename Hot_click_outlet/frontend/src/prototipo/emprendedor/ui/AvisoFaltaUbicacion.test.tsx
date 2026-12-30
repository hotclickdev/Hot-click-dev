import { renderToStaticMarkup } from 'react-dom/server'
import { StaticRouter } from 'react-router-dom'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import AvisoFaltaUbicacion from './AvisoFaltaUbicacion'
import MenuPage from '@/prototipo/compartido/MenuPage'
import ProductosPage from '@/prototipo/compartido/ProductosPage'
import { SellerPlanProvider } from '@/prototipo/compartido/SellerPlanContext'
import { PLAN_NEGOCIO_PLUS, PLAN_PYME } from '@/prototipo/compartido/plan'
import type { EstadoUbicacionDespacho } from '@/prototipo/compartido/ubicacionDespachoEstado'

const estadoMock = vi.hoisted(() => ({
  actual: null as EstadoUbicacionDespacho | null,
}))

const permisoMock = vi.hoisted(() => ({
  capacidades: ['stock'] as string[] | null,
}))

vi.mock('../hooks/useUbicacionDespacho', () => ({
  useUbicacionDespacho: () => ({ estado: estadoMock.actual, cargando: false }),
}))

vi.mock('@/utils/capacidades', async () => {
  const actual = await vi.importActual<typeof import('@/utils/capacidades')>('@/utils/capacidades')
  return {
    ...actual,
    usePuedeSegmento: () => (segmento: string) => actual.puedeSegmento(permisoMock.capacidades, segmento),
  }
})

vi.mock('@/components/ui/BrandLogo', () => ({ default: () => null }))
vi.mock('@/features/encargos/useEncargos', () => ({ useEncargosPendientesCount: () => ({ data: 0 }) }))
vi.mock('@/features/guiaTienda/GuiaTiendaLista', () => ({ default: () => null }))
vi.mock('@/prototipo/compartido/OnboardingPrimeraVez', () => ({ default: () => null }))
vi.mock('@/prototipo/compartido/AvisoFacturaHotclick', () => ({ default: () => null }))
vi.mock('@/prototipo/compartido/AvisoFacturaPedidos', () => ({ default: () => null }))
vi.mock('@/prototipo/compartido/motion/EntradaPagina', () => ({ default: ({ children }: { children?: unknown }) => children }))
vi.mock('@/prototipo/compartido/motion/ListaStagger', () => ({
  ListaStagger: ({ children }: { children?: unknown }) => children,
  ItemListaStagger: ({ children }: { children?: unknown }) => children,
}))
vi.mock('framer-motion', () => ({
  motion: new Proxy({}, { get: () => ({ children }: { children?: unknown }) => children }),
  useReducedMotion: () => true,
}))
vi.mock('react-i18next', () => ({ useTranslation: () => ({ t: (clave: string) => clave }) }))
vi.mock('@/prototipo/compartido/useCatalogoVendedor', () => ({
  useCatalogoVendedor: () => ({ seller: [], cargando: false, error: null }),
}))
vi.mock('@/prototipo/compartido/ProductosListaVista', () => ({
  default: ({ encabezado }: { encabezado?: unknown }) => encabezado,
}))

function pintar(contenido: React.ReactNode): string {
  return renderToStaticMarkup(<StaticRouter location="/">{contenido}</StaticRouter>)
}

describe('AvisoFaltaUbicacion', () => {
  beforeEach(() => {
    estadoMock.actual = { tieneUbicacion: false, obligatoria: true }
  })

  it('usa la ruta de bodegas del emprendedor por defecto', () => {
    const html = pintar(<AvisoFaltaUbicacion />)
    expect(html).toContain('data-mm="seller-aviso-ubicacion"')
    expect(html).toContain('href="/emprendedor/opciones/bodegas/nueva"')
    expect(html).toContain('Cargar ubicación')
  })

  it('respeta la ruta recibida por prop', () => {
    const html = pintar(<AvisoFaltaUbicacion to="/pyme/bodegas/nueva" />)
    expect(html).toContain('href="/pyme/bodegas/nueva"')
  })

  it('no avisa si el negocio ya tiene ubicación', () => {
    estadoMock.actual = { tieneUbicacion: true, obligatoria: false }
    expect(pintar(<AvisoFaltaUbicacion />)).toBe('')
  })
})

describe('AvisoFaltaUbicacion en Menú y Mis Productos', () => {
  beforeEach(() => {
    estadoMock.actual = { tieneUbicacion: false, obligatoria: true }
    permisoMock.capacidades = ['stock']
  })

  it.each([
    ['pyme', PLAN_PYME, '/pyme/bodegas/nueva'],
    ['negocio plus', PLAN_NEGOCIO_PLUS, '/negocio-plus/bodegas/nueva'],
  ])('muestra el aviso en Menú y Productos para %s con permiso de bodegas', (_nombre, plan, ruta) => {
    const menu = pintar(
      <SellerPlanProvider plan={plan}>
        <MenuPage />
      </SellerPlanProvider>,
    )
    expect(menu).toContain('data-mm="seller-aviso-ubicacion"')
    expect(menu).toContain(`href="${ruta}"`)

    const productos = pintar(
      <SellerPlanProvider plan={plan}>
        <ProductosPage />
      </SellerPlanProvider>,
    )
    expect(productos).toContain('data-mm="seller-aviso-ubicacion"')
    expect(productos).toContain(`href="${ruta}"`)
  })

  it('no muestra el aviso si el empleado no tiene permiso de bodegas', () => {
    permisoMock.capacidades = ['productos']

    const menu = pintar(
      <SellerPlanProvider plan={PLAN_PYME}>
        <MenuPage />
      </SellerPlanProvider>,
    )
    expect(menu).not.toContain('data-mm="seller-aviso-ubicacion"')

    const productos = pintar(
      <SellerPlanProvider plan={PLAN_PYME}>
        <ProductosPage />
      </SellerPlanProvider>,
    )
    expect(productos).not.toContain('data-mm="seller-aviso-ubicacion"')
  })
})
