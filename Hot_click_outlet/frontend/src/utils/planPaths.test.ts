import { describe, expect, it } from 'vitest'
import { rutaCuentaSeller, rutaSellerDesdeAdmin } from './planPaths'

describe('rutaCuentaSeller', () => {
  it('anida bajo opciones para Emprendedor', () => {
    expect(rutaCuentaSeller('EMPRENDEDOR', 'bodegas')).toBe('opciones/bodegas')
    expect(rutaCuentaSeller('EMPRENDEDOR', 'negocio')).toBe('opciones/negocio')
  })

  it('usa paths planos para PYME y Negocio Plus', () => {
    expect(rutaCuentaSeller('PYME', 'bodegas')).toBe('bodegas')
    expect(rutaCuentaSeller('NEGOCIO_PLUS', 'bodegas/nueva')).toBe('bodegas/nueva')
  })
})

describe('rutaSellerDesdeAdmin', () => {
  it('remap de bodegas según plan', () => {
    expect(rutaSellerDesdeAdmin('/admin/bodegas', '', 'EMPRENDEDOR')).toBe('/emprendedor/opciones/bodegas')
    expect(rutaSellerDesdeAdmin('/admin/bodegas', '', 'PYME')).toBe('/pyme/bodegas')
    expect(rutaSellerDesdeAdmin('/admin/bodegas', '', 'NEGOCIO_PLUS')).toBe('/negocio-plus/bodegas')
  })

  it('equipo llega a la pantalla de Equipo en los tres planes', () => {
    expect(rutaSellerDesdeAdmin('/admin/equipo', '', 'EMPRENDEDOR')).toBe('/emprendedor/opciones/equipo')
    expect(rutaSellerDesdeAdmin('/admin/equipo', '', 'PYME')).toBe('/pyme/equipo')
    expect(rutaSellerDesdeAdmin('/admin/equipo', '', 'NEGOCIO_PLUS')).toBe('/negocio-plus/equipo')
  })

  it('remap de mi-empresa según plan', () => {
    expect(rutaSellerDesdeAdmin('/admin/mi-empresa', '', 'EMPRENDEDOR')).toBe('/emprendedor/opciones/negocio')
    expect(rutaSellerDesdeAdmin('/admin/mi-empresa', '', 'PYME')).toBe('/pyme/negocio')
  })

  it.each([
    ['/admin/ventas', '', 'EMPRENDEDOR', '/emprendedor/pedidos'],
    ['/admin/ventas/123', '', 'PYME', '/pyme/pedidos'],
    ['/admin/ventas', '', 'NEGOCIO_PLUS', '/negocio-plus/pedidos'],
    ['/admin/finanzas', '', 'EMPRENDEDOR', '/emprendedor/reportes'],
    ['/admin/finanzas/mensual', '', 'PYME', '/pyme/reportes'],
    ['/admin/finanzas', '', 'NEGOCIO_PLUS', '/negocio-plus/reportes'],
    ['/admin/categorias', '', 'EMPRENDEDOR', '/emprendedor/productos'],
    ['/admin/categorias/7', '', 'PYME', '/pyme/productos'],
    ['/admin/ofertas', '', 'NEGOCIO_PLUS', '/negocio-plus/productos'],
    ['/admin/ofertas/5', '', 'PYME', '/pyme/productos'],
    ['/admin/clientes', '', 'EMPRENDEDOR', '/emprendedor'],
    ['/admin/clientes/9', '', 'PYME', '/pyme'],
    ['/admin/compras', '', 'NEGOCIO_PLUS', '/negocio-plus'],
    ['/admin/proveedores', '', 'PYME', '/pyme'],
    ['/admin/blog/mi-post', '', 'EMPRENDEDOR', '/emprendedor'],
    ['/admin/ventas', '?estado=ABIERTO', 'PYME', '/pyme/pedidos?estado=ABIERTO'],
    ['/admin/finanzas', '?mes=11', 'EMPRENDEDOR', '/emprendedor/reportes?mes=11'],
    ['/admin/categorias', '?q=silla', 'NEGOCIO_PLUS', '/negocio-plus/productos?q=silla'],
    ['/admin/clientes', '?q=ana', 'PYME', '/pyme?q=ana'],
  ])('%s%s en %s llega a %s', (ruta, search, plan, destino) => {
    expect(rutaSellerDesdeAdmin(ruta, search, plan)).toBe(destino)
  })
})
