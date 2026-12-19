import { readFileSync } from 'node:fs'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router-dom'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { describe, expect, it, vi } from 'vitest'
import '@/i18n'
import AccionesCompra from '@/pages/producto/AccionesCompra'
import HeaderMovil from '@/components/comprador/header/HeaderMovil'
import type { Producto } from '@/types/producto'
import { PLAN_EMPRENDEDOR, PLAN_NEGOCIO_PLUS, PLAN_PYME } from './plan'
import { subtituloMisProductos } from './productosListaHelpers'

const leer = (ruta: string) => readFileSync(new URL(ruta, import.meta.url), 'utf8')

describe('C-15: «Mis Productos» no muestra un usuario de prueba', () => {
  it('el subtítulo es el nombre del negocio de la sesión, o nada', () => {
    expect(subtituloMisProductos('PRUEBA QA PyME')).toBe('PRUEBA QA PyME')
    expect(subtituloMisProductos('  ')).toBeUndefined()
    expect(subtituloMisProductos(null)).toBeUndefined()
  })

  it('ni la página ni la configuración de planes traen «Outlet · qa2.emprendedor» / «qa.negocioplus.demo»', () => {
    for (const plan of [PLAN_EMPRENDEDOR, PLAN_PYME, PLAN_NEGOCIO_PLUS]) {
      expect(plan.usuario).not.toMatch(/qa|demo|\./i)
    }
    expect(leer('./ProductosPage.tsx')).not.toContain('Outlet ·')
    expect(leer('../emprendedor/pages/ProductosPage.tsx')).not.toContain('Outlet ·')
  })
})

const producto = { id: 84, nombreProducto: 'Galletas', precio: 4200, stock: 5 } as unknown as Producto

function barra() {
  return renderToStaticMarkup(createElement(AccionesCompra, {
    variante: 'barra', product: producto, quantity: 2, atMax: false, inStock: true, agotado: false, cotizable: false,
    justAdded: false, enviandoEncargo: false, turnstileBloqueaSubmit: false, tallaSeleccionada: null,
    onDecrease: () => {}, onIncrease: () => {}, onAdd: () => {},
  }))
}

describe('C-24: áreas tocables de 44×44 en el celular', () => {
  it('«−» y «+» de cantidad tienen un área táctil de 44×44 (size-11) sin cambiar el ancho visible de 10 px', () => {
    const botones = barra().match(/<button[^>]*aria-label="[^"]*"[^>]*>[−+]<\/button>/g) ?? []
    expect(botones).toHaveLength(2)
    for (const b of botones) {
      expect(b).toContain('after:size-11')
      expect(b).toContain('w-[10px]')
    }
  })

  const cabecera = () => renderToStaticMarkup(createElement(QueryClientProvider, { client: new QueryClient() },
    createElement(MemoryRouter, null, createElement(HeaderMovil, { onBuscarConFoto: () => {} }))))

  it('Favoritos y Carrito de la cabecera móvil clásica miden al menos 44×44', () => {
    vi.stubEnv('VITE_FF_NAVEGACION_V2', 'false')
    try {
      const enlaces = cabecera().match(/<a[^>]*href="\/(wishlist|carrito)"[^>]*>/g) ?? []
      expect(enlaces).toHaveLength(2)
      for (const a of enlaces) expect(a).toMatch(/min-h-11 min-w-11/)
    } finally { vi.unstubAllEnvs() }
  })

  it('el Carrito de la cabecera móvil del Mixto 4 (encendido por defecto) mide 44×44', () => {
    const enlaces = cabecera().match(/<a[^>]*href="\/carrito"[^>]*>/g) ?? []
    expect(enlaces).toHaveLength(1)
    expect(enlaces[0]).toMatch(/size-11/)
  })
})

describe('C-25: el banner de cookies no tapa la barra «Agregar» de la ficha', () => {
  it('la barra fija publica su alto con useDockInferior (el banner se apila encima)', () => {
    const src = readFileSync(new URL('../../pages/producto/AccionesCompra.tsx', import.meta.url), 'utf8')
    expect(src).toContain('useDockInferior<HTMLDivElement>()')
    expect(src).toMatch(/<div ref=\{dock\} className="fixed inset-x-0 bottom-0/)
  })
})
