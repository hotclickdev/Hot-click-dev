import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { StaticRouter } from 'react-router-dom'
import { describe, expect, it, vi } from 'vitest'
import BotonesAgregarProducto from './BotonesAgregarProducto'
import BodegasListaVista, { type BodegaListaItem } from './BodegasListaVista'
import EnvioPropioBodegaLista from './EnvioPropioBodegaLista'

// zustand en SSR lee el estado inicial, así que se simula el store (dueño sin membresía = null).
const auth = vi.hoisted(() => ({ capacidades: null as readonly string[] | null }))
vi.mock('@/store/authStore', () => ({
  default: (sel: (s: typeof auth) => unknown) => sel(auth),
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

describe('Acciones de edición según capacidades del equipo', () => {
  it('dueño sin capacidades (null) ve todo como hoy', () => {
    auth.capacidades = null
    expect(pintarBotones()).toContain('Producto de catálogo')
    expect(pintarBodegas()).toContain('+ Nueva bodega')
    expect(pintarBodegas(true)).toContain('Cta alternativa')
    expect(pintarEnvioPropio()).toContain('role="switch"')
  })

  it('EDITOR ve los botones y los campos de envío propio', () => {
    auth.capacidades = EDITOR
    expect(pintarBotones()).toContain('Producto de catálogo')
    expect(pintarBodegas()).toContain('+ Nueva bodega')
    expect(pintarBodegas(true)).toContain('Cta alternativa')
    expect(pintarEnvioPropio()).toContain('role="switch"')
  })

  it('LECTURA ve las listas sin botones de cambio ni campos', () => {
    auth.capacidades = LECTURA
    expect(pintarBotones()).not.toContain('Producto de catálogo')
    const lista = pintarBodegas()
    expect(lista).toContain('Bodega Central')
    expect(lista).not.toContain('+ Nueva bodega')
    expect(pintarBodegas(true)).not.toContain('Cta alternativa')
    expect(pintarEnvioPropio()).not.toContain('role="switch"')
  })

  it('el pin de la bodega solo se puede marcar con permiso de editar', () => {
    auth.capacidades = EDITOR
    expect(pintarBodegas()).toContain('Marcar en el mapa')

    auth.capacidades = LECTURA
    expect(pintarBodegas()).not.toContain('Marcar en el mapa')
  })
})
