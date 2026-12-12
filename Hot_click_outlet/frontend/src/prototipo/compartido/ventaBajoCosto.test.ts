import { describe, expect, it } from 'vitest'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { I18nextProvider } from 'react-i18next'
import i18n from '@/i18n'
import { vendeBajoCosto } from './ventaBajoCosto'
import AvisoVentaBajoCosto from './AvisoVentaBajoCosto'
import { cuerpoAltaProductoVendedor, cuerpoProductoVendedor, STOCK_MINIMO_ALTA } from './catalogoVendedorApi'
import { validarPasoProducto, type DatosPasoProducto } from './productoVendedorPasos'

async function aviso(lng: string, compra: string, venta: string): Promise<string> {
  await i18n.changeLanguage(lng)
  return renderToStaticMarkup(
    createElement(I18nextProvider, { i18n }, createElement(AvisoVentaBajoCosto, { compra, venta })),
  )
}

const datosPaso: DatosPasoProducto = {
  personalizado: false,
  nombre: 'PRUEBA QA',
  categoriaId: '1',
  compra: '5000',
  venta: '3000',
  stock: '4',
  descripcion: '',
  instrucciones: '',
  modoPrecio: 'COTIZACION',
  precioMin: '',
  precioMax: '',
}

const datosAlta = {
  nombre: 'PRUEBA QA',
  precioCompra: '5000',
  precioVenta: '3000',
  descripcion: '',
  stock: '4',
  categoria: 'Ropa',
  categoriaId: '1',
}

/** H-66: compra ₡5.000 y venta ₡3.000 se publicaba sin ningún aviso; y nacía «bajo en stock». */
describe('H-66: venta por debajo del costo', () => {
  it('vendeBajoCosto solo con los dos precios y venta < compra', () => {
    expect(vendeBajoCosto('5000', '3000')).toBe(true)
    expect(vendeBajoCosto('3000', '5000')).toBe(false)
    expect(vendeBajoCosto('3000', '3000')).toBe(false)
    expect(vendeBajoCosto('', '3000')).toBe(false)
    expect(vendeBajoCosto('5000', '')).toBe(false)
    expect(vendeBajoCosto('0', '3000')).toBe(false)
  })

  it('muestra el aviso amarillo en es/en/pt y nada si el precio está bien', async () => {
    const es = await aviso('es', '5000', '3000')
    expect(es).toContain('Vendés por debajo de tu costo.')
    expect(es).toContain('bg-hc-warning-bg')
    expect(await aviso('en', '5000', '3000')).toContain("selling below your cost")
    expect(await aviso('pt', '5000', '3000')).toContain('abaixo do seu custo')
    expect(await aviso('es', '3000', '5000')).toBe('')
    await i18n.changeLanguage('es')
  })

  it('no bloquea: el paso «Precios» sigue siendo válido', () => {
    expect(validarPasoProducto(2, datosPaso, false)).toBeNull()
  })

  it('el alta manda stockMinimo = 1; la edición no lo pisa', () => {
    expect(STOCK_MINIMO_ALTA).toBe(1)
    expect(cuerpoAltaProductoVendedor(datosAlta).stockMinimo).toBe(1)
    expect('stockMinimo' in cuerpoProductoVendedor(datosAlta)).toBe(false)
  })
})
