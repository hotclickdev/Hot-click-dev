import { readFileSync } from 'node:fs'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { createRoutesFromElements, matchRoutes, type RouteObject } from 'react-router-dom'
import { rutaSeller } from './plan'
import { rutasVendedor } from './SellerRoutes'

const leer = (ruta: string) => readFileSync(new URL(ruta, import.meta.url), 'utf8')
const ruta = (segmento = '') => rutaSeller('/pyme', segmento)

/** Ruta final (la hoja) que recibe `pathname` dentro del panel PYME / Negocio Plus, sin montar nada. */
function hoja(pathname: string): RouteObject | undefined {
  const arbol = createRoutesFromElements(rutasVendedor(ruta))
  return matchRoutes(arbol, pathname)?.at(-1)?.route
}

/** El elemento es un `<Navigate to=...>`; devuelve a dónde va (o undefined si es otra pantalla). */
function destinoDeNavigate(route: RouteObject | undefined): string | undefined {
  const el = route?.element as { type?: { name?: string }; props?: { to?: string } } | undefined
  return el?.type?.name === 'Navigate' ? el.props?.to : undefined
}

afterEach(() => vi.unstubAllEnvs())

describe('productos/importar con el interruptor VITE_FF_IMPORTAR_PRODUCTOS (P1-1)', () => {
  it('apagado: no es una pantalla, vuelve a la lista de productos (no cae en productos/:id)', () => {
    vi.stubEnv('VITE_FF_IMPORTAR_PRODUCTOS', '')
    const destino = hoja('/productos/importar')
    expect(destino?.path).toBe('productos/importar')
    expect(destinoDeNavigate(destino)).toBe('/pyme/productos')
  })

  it('apagado con cualquier valor que no sea exactamente "true"', () => {
    vi.stubEnv('VITE_FF_IMPORTAR_PRODUCTOS', 'false')
    expect(destinoDeNavigate(hoja('/productos/importar'))).toBe('/pyme/productos')
  })

  it('encendido: es la pantalla de importar, sin redirección', () => {
    vi.stubEnv('VITE_FF_IMPORTAR_PRODUCTOS', 'true')
    const destino = hoja('/productos/importar')
    expect(destino?.path).toBe('productos/importar')
    expect(destinoDeNavigate(destino)).toBeUndefined()
  })
})

describe('productos/:id ya no es el detalle de maqueta (P1-1)', () => {
  it('redirige a la pantalla real del producto (editar), no a una maqueta', () => {
    const destino = hoja('/productos/123')
    expect(destino?.path).toBe('productos/:id')
    expect(destinoDeNavigate(destino)).toBeUndefined() // es un componente que arma el destino con el id
    expect((destino?.element as { type?: { name?: string } }).type?.name).toBe('RedirigirAProductoReal')
    expect(leer('./SellerRoutes.tsx')).not.toContain('ProductoDetallePage')
  })

  it('la tarjeta de «Tienda» enlaza a la pantalla real del producto', () => {
    const tienda = leer('./TiendaPublicaPage.tsx')
    expect(tienda).toContain('ruta(`productos/${item.id}/editar`)')
    expect(tienda).not.toMatch(/ruta\(`productos\/\$\{item\.id\}`\)/)
  })

  it('productos/:id/editar sigue siendo la pantalla del producto', () => {
    expect(hoja('/productos/123/editar')?.path).toBe('productos/:id/editar')
  })
})
