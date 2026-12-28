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

  it('ventas llega a pedidos en los tres planes', () => {
    expect(rutaSellerDesdeAdmin('/admin/ventas', '', 'EMPRENDEDOR')).toBe('/emprendedor/pedidos')
    expect(rutaSellerDesdeAdmin('/admin/ventas/123', '', 'PYME')).toBe('/pyme/pedidos')
    expect(rutaSellerDesdeAdmin('/admin/ventas', '', 'NEGOCIO_PLUS')).toBe('/negocio-plus/pedidos')
  })

  it('finanzas llega a reportes en los tres planes', () => {
    expect(rutaSellerDesdeAdmin('/admin/finanzas', '', 'EMPRENDEDOR')).toBe('/emprendedor/reportes')
    expect(rutaSellerDesdeAdmin('/admin/finanzas/mensual', '', 'PYME')).toBe('/pyme/reportes')
    expect(rutaSellerDesdeAdmin('/admin/finanzas', '', 'NEGOCIO_PLUS')).toBe('/negocio-plus/reportes')
  })

  it('categorias, ofertas y sus subrutas llegan a productos', () => {
    expect(rutaSellerDesdeAdmin('/admin/categorias', '', 'EMPRENDEDOR')).toBe('/emprendedor/productos')
    expect(rutaSellerDesdeAdmin('/admin/categorias/7', '', 'PYME')).toBe('/pyme/productos')
    expect(rutaSellerDesdeAdmin('/admin/ofertas', '', 'NEGOCIO_PLUS')).toBe('/negocio-plus/productos')
    expect(rutaSellerDesdeAdmin('/admin/ofertas/5', '', 'PYME')).toBe('/pyme/productos')
  })

  it('clientes, compras, proveedores y blog llegan al inicio del panel', () => {
    expect(rutaSellerDesdeAdmin('/admin/clientes', '', 'EMPRENDEDOR')).toBe('/emprendedor')
    expect(rutaSellerDesdeAdmin('/admin/clientes/9', '', 'PYME')).toBe('/pyme')
    expect(rutaSellerDesdeAdmin('/admin/compras', '', 'NEGOCIO_PLUS')).toBe('/negocio-plus')
    expect(rutaSellerDesdeAdmin('/admin/proveedores', '', 'PYME')).toBe('/pyme')
    expect(rutaSellerDesdeAdmin('/admin/blog/mi-post', '', 'EMPRENDEDOR')).toBe('/emprendedor')
  })

  it('las secciones retiradas conservan los parámetros de búsqueda', () => {
    expect(rutaSellerDesdeAdmin('/admin/ventas', '?estado=ABIERTO', 'PYME')).toBe('/pyme/pedidos?estado=ABIERTO')
    expect(rutaSellerDesdeAdmin('/admin/finanzas', '?mes=11', 'EMPRENDEDOR')).toBe('/emprendedor/reportes?mes=11')
    expect(rutaSellerDesdeAdmin('/admin/categorias', '?q=silla', 'NEGOCIO_PLUS')).toBe('/negocio-plus/productos?q=silla')
    expect(rutaSellerDesdeAdmin('/admin/clientes', '?q=ana', 'PYME')).toBe('/pyme?q=ana')
  })
})
