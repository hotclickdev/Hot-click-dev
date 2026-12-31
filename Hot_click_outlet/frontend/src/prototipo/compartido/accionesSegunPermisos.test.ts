import { createElement, type ReactElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { StaticRouter } from 'react-router-dom'
import { describe, expect, it, vi } from 'vitest'
import BotonesAgregarProducto from './BotonesAgregarProducto'
import BodegasListaVista, { type BodegaListaItem } from './BodegasListaVista'
import EnvioPropioBodegaLista from './EnvioPropioBodegaLista'
import ElegirTipoProductoPage from './ElegirTipoProductoPage'
import FilaProductoLista from './FilaProductoLista'
import AvisoFaltaUbicacion from '@/prototipo/emprendedor/ui/AvisoFaltaUbicacion'

// zustand en SSR lee el estado inicial, así que se simula el store (dueño sin membresía = null).
const auth = vi.hoisted(() => ({ capacidades: null as readonly string[] | null }))
vi.mock('@/store/authStore', () => ({
  default: (sel: (s: typeof auth) => unknown) => sel(auth),
}))

vi.mock('react-i18next', () => ({ useTranslation: () => ({ t: (k: string) => k }) }))
vi.mock('./SellerPlanContext', () => ({ useSellerRuta: () => (s: string) => `/pyme/${s}` }))
vi.mock('./useRequisitoBodega', () => ({ useRequisitoBodega: () => 'ok' }))
vi.mock('@/prototipo/emprendedor/hooks/useUbicacionDespacho', () => ({
  useUbicacionDespacho: () => ({ estado: { tieneUbicacion: false, obligatoria: true }, cargando: false }),
}))

const EDITOR = ['pos', 'pedidos', 'productos', 'stock', 'clientes', 'editar']
const LECTURA = ['pos', 'pedidos', 'productos', 'stock', 'clientes']

const BODEGAS: BodegaListaItem[] = [
  { id: '1', nombre: 'Bodega Central', ubicacion: 'San José', productos: 3, principal: true },
]

function pintarBotones(): string {
  return renderToStaticMarkup(
    createElement(StaticRouter, null, createElement(BotonesAgregarProducto, { baseNuevo: '/productos/nuevo' })),
  )
}

function pintarBodegas(ctaNueva = false): string {
  return renderToStaticMarkup(
    createElement(
      StaticRouter,
      null,
      createElement(BodegasListaVista, {
        bodegas: BODEGAS,
        cargando: false,
        error: null,
        rutaNueva: '/bodegas/nueva',
        ...(ctaNueva ? { ctaNueva: createElement('a', { href: '/bodegas/nueva' }, 'Cta alternativa') } : {}),
      }),
    ),
  )
}

function pintarEnvioPropio(): string {
  return renderToStaticMarkup(
    createElement(
      StaticRouter,
      null,
      createElement(EnvioPropioBodegaLista, { bodegaId: '1' }),
    ),
  )
}

function pintar(nodo: ReactElement): string {
  return renderToStaticMarkup(createElement(StaticRouter, { location: '/' }, nodo))
}

const fila = () => createElement(FilaProductoLista, {
  producto: { id: '1', nombre: 'Café', categoria: 'Otros', precio: 100, estado: 'Publicado', reciente: false },
  to: '/productos/1/editar',
})

describe('Sin callejones para quien solo lee', () => {
  // `null` = dueño o soporte en «Ver como el negocio».
  it.each([[null], [EDITOR]])('con permiso (%j) entra al menú y tiene los enlaces', (capacidades) => {
    auth.capacidades = capacidades
    expect(pintar(createElement(ElegirTipoProductoPage))).toContain('Producto de catálogo')
    expect(pintar(fila())).toContain('href="/productos/1/editar"')
    expect(pintar(createElement(AvisoFaltaUbicacion))).toContain('<a ')
  })

  it('LECTURA no ve el menú ni enlaces, pero sí el producto y el aviso', () => {
    auth.capacidades = LECTURA
    expect(pintar(createElement(ElegirTipoProductoPage))).toBe('')
    expect(pintar(fila())).toContain('Café')
    expect(pintar(fila())).not.toContain('<a ')
    const aviso = pintar(createElement(AvisoFaltaUbicacion))
    expect(aviso).toContain('role="alert"')
    expect(aviso).not.toContain('<a ')
  })
})

describe('Acciones de edición según capacidades del equipo', () => {
  it('dueño sin capacidades (null) ve todo como hoy', () => {
    auth.capacidades = null
    expect(pintarBotones()).toContain('admin.vendedor.catalogo.agregarCatalogo')
    expect(pintarBodegas()).toContain('admin.vendedor.bodegas.nueva')
    expect(pintarBodegas(true)).toContain('Cta alternativa')
    expect(pintarEnvioPropio()).toContain('role="switch"')
  })

  it('EDITOR ve los botones y los campos de envío propio', () => {
    auth.capacidades = EDITOR
    expect(pintarBotones()).toContain('admin.vendedor.catalogo.agregarCatalogo')
    expect(pintarBodegas()).toContain('admin.vendedor.bodegas.nueva')
    expect(pintarBodegas(true)).toContain('Cta alternativa')
    expect(pintarEnvioPropio()).toContain('role="switch"')
  })

  it('LECTURA ve las listas sin botones de cambio ni campos', () => {
    auth.capacidades = LECTURA
    expect(pintarBotones()).not.toContain('admin.vendedor.catalogo.agregarCatalogo')
    const lista = pintarBodegas()
    expect(lista).toContain('Bodega Central')
    expect(lista).not.toContain('admin.vendedor.bodegas.nueva')
    expect(pintarBodegas(true)).not.toContain('Cta alternativa')
    expect(pintarEnvioPropio()).not.toContain('role="switch"')
  })

  it('el pin de la bodega solo se puede marcar con permiso de editar', () => {
    auth.capacidades = EDITOR
    expect(pintarBodegas()).toContain('admin.vendedor.bodegas.marcarMapa')

    auth.capacidades = LECTURA
    expect(pintarBodegas()).not.toContain('admin.vendedor.bodegas.marcarMapa')
  })
})
