import { describe, expect, it } from 'vitest'
import {
  MAX_POR_PRODUCTO,
  TAMANOS_ETIQUETA,
  codigoDeProducto,
  codigoLegible,
  cssImpresion,
  expandirEtiquetas,
  filtrarPorTexto,
  limitarCantidad,
  paginarEtiquetas,
  type ProductoEtiquetable,
} from './etiquetasHelpers'

const P: ProductoEtiquetable[] = [
  { id: '1', nombre: 'Camisa roja', precio: 8500, barcode: '7501', sku: 'CAM-R' },
  { id: '2', nombre: 'Gorra', precio: 4000, barcode: null, sku: 'GOR-1' },
  { id: '3', nombre: 'Sin código', precio: 100, barcode: ' ', sku: null },
  { id: '4', nombre: 'Tilde', precio: 100, barcode: 'camión', sku: 'ok-4' },
]

describe('codigoDeProducto', () => {
  it('prefiere barcode, cae al SKU y descarta lo que Code 128 no soporta', () => {
    expect(codigoDeProducto(P[0])).toEqual({ valor: '7501', origen: 'barcode' })
    expect(codigoDeProducto(P[1])).toEqual({ valor: 'GOR-1', origen: 'sku' })
    expect(codigoDeProducto(P[2])).toBeNull()
    expect(codigoDeProducto(P[3])).toEqual({ valor: 'ok-4', origen: 'sku' })
  })
})

describe('cantidades y expansión', () => {
  it('limita entre 1 y el máximo', () => {
    expect(limitarCantidad(0)).toBe(1)
    expect(limitarCantidad(-5)).toBe(1)
    expect(limitarCantidad(2.9)).toBe(2)
    expect(limitarCantidad(1000)).toBe(MAX_POR_PRODUCTO)
    expect(limitarCantidad(Number.NaN)).toBe(1)
  })

  it('repite cada producto por su cantidad y omite los que no tienen código', () => {
    const { etiquetas, recortado } = expandirEtiquetas(P, { '1': 2, '2': 1, '3': 5 })
    expect(etiquetas.map((e) => e.codigo)).toEqual(['7501', '7501', 'GOR-1'])
    expect(new Set(etiquetas.map((e) => e.clave)).size).toBe(3)
    expect(recortado).toBe(false)
  })

  it('corta en el tope total y lo avisa', () => {
    const { etiquetas, recortado } = expandirEtiquetas(P, { '1': 50, '2': 50 }, 60)
    expect(etiquetas).toHaveLength(60)
    expect(recortado).toBe(true)
  })
})

describe('páginas y legibilidad', () => {
  const tam = (id: string) => TAMANOS_ETIQUETA.find((t) => t.id === id)!

  it('rollo: una etiqueta por página; hoja: columnas × filas', () => {
    const { etiquetas } = expandirEtiquetas(P, { '1': 31 })
    expect(paginarEtiquetas(etiquetas, tam('rollo50x25'))).toHaveLength(31)
    expect(paginarEtiquetas(etiquetas, tam('carta_3x10')).map((p) => p.length)).toEqual([30, 1])
    expect(paginarEtiquetas(etiquetas, tam('a4_3x8')).map((p) => p.length)).toEqual([24, 7])
    expect(paginarEtiquetas([], tam('a4_3x8'))).toEqual([])
  })

  it.each(TAMANOS_ETIQUETA.filter((t) => t.hoja).map((t) => [t.id, t] as const))('%s: la cuadrícula cabe en el papel', (_id, t) => {
    const h = t.hoja!
    expect(2 * h.margenLateralMm + h.columnas * t.anchoMm + (h.columnas - 1) * h.separacionMm).toBeLessThanOrEqual(h.anchoMm)
    expect(h.margenSuperiorMm + h.filas * t.altoMm).toBeLessThanOrEqual(h.altoMm - 0.5)
  })

  it('un EAN-13 se lee en todos los tamaños; un código de 30 caracteres solo en la etiqueta ancha', () => {
    for (const t of TAMANOS_ETIQUETA) expect(codigoLegible('7501031311309', t)).toBe(true)
    expect(codigoLegible('X'.repeat(30), tam('rollo50x25'))).toBe(false)
    expect(codigoLegible('X'.repeat(30), tam('rollo100x50'))).toBe(true)
  })
})

describe('filtro y CSS', () => {
  it('busca por nombre, SKU o código sin distinguir mayúsculas', () => {
    expect(filtrarPorTexto(P, 'CAMISA').map((p) => p.id)).toEqual(['1'])
    expect(filtrarPorTexto(P, 'gor-1').map((p) => p.id)).toEqual(['2'])
    expect(filtrarPorTexto(P, '7501').map((p) => p.id)).toEqual(['1'])
    expect(filtrarPorTexto(P, '  ')).toHaveLength(4)
  })

  it('el rollo imprime página del tamaño de la etiqueta y la hoja usa A4 en cuadrícula', () => {
    const rollo = cssImpresion(TAMANOS_ETIQUETA[0])
    expect(rollo).toContain('size:50mm 25mm')
    expect(rollo).toContain('break-after:page')
    const hoja = cssImpresion(TAMANOS_ETIQUETA.find((t) => t.id === 'a4_3x8')!)
    expect(hoja).toContain('size:A4')
    expect(hoja).toContain('grid-template-columns:repeat(3, 70mm)')
  })
})
