import { barrasCode128, esCodigoValido } from './code128'

/** Hoja de etiquetas adhesivas: medidas en milímetros del papel, sus márgenes y la separación entre columnas. */
type HojaEtiquetas = {
  papel: 'A4' | 'letter'
  anchoMm: number
  altoMm: number
  columnas: number
  filas: number
  margenSuperiorMm: number
  margenLateralMm: number
  separacionMm: number
}

export type TamanoEtiqueta = {
  id: 'rollo50x25' | 'rollo60x40' | 'rollo100x50' | 'carta_3x10' | 'a4_3x8'
  anchoMm: number
  altoMm: number
  /** Sin hoja = rollo: una etiqueta por página del tamaño exacto. */
  hoja?: HojaEtiquetas
  /** Tamaño base del texto en puntos. */
  fuentePt: number
}

export const TAMANOS_ETIQUETA: readonly TamanoEtiqueta[] = [
  { id: 'rollo50x25', anchoMm: 50, altoMm: 25, fuentePt: 7 },
  { id: 'rollo60x40', anchoMm: 60, altoMm: 40, fuentePt: 9 },
  { id: 'rollo100x50', anchoMm: 100, altoMm: 50, fuentePt: 12 },
  {
    id: 'carta_3x10', anchoMm: 66.675, altoMm: 25.4, fuentePt: 7,
    hoja: { papel: 'letter', anchoMm: 215.9, altoMm: 279.4, columnas: 3, filas: 10, margenSuperiorMm: 12.7, margenLateralMm: 4.76, separacionMm: 3.175 },
  },
  {
    id: 'a4_3x8', anchoMm: 70, altoMm: 37, fuentePt: 9,
    hoja: { papel: 'A4', anchoMm: 210, altoMm: 297, columnas: 3, filas: 8, margenSuperiorMm: 0, margenLateralMm: 0, separacionMm: 0 },
  },
]

export const MAX_ETIQUETAS = 500
export const MAX_POR_PRODUCTO = 99

/** Relleno interior de la etiqueta, por lado. */
const RELLENO_MM = 1.5
/** Barra más fina que leen con seguridad los lectores comunes (7,5 milésimas de pulgada). */
export const MODULO_MINIMO_MM = 0.19

export type ProductoEtiquetable = {
  id: string
  nombre: string
  /** `null` = precio por cotización o por rango: la etiqueta sale sin precio. */
  precio: number | null
  barcode?: string | null
  sku?: string | null
}

/** Valor del código de barras: primero el barcode, si no el SKU; `null` si ninguno sirve para Code 128. */
export function codigoDeProducto(p: Pick<ProductoEtiquetable, 'barcode' | 'sku'>): { valor: string; origen: 'barcode' | 'sku' } | null {
  const barcode = p.barcode?.trim() ?? ''
  if (esCodigoValido(barcode)) return { valor: barcode, origen: 'barcode' }
  const sku = p.sku?.trim() ?? ''
  if (esCodigoValido(sku)) return { valor: sku, origen: 'sku' }
  return null
}

/** `false` si las barras quedarían demasiado finas para leerse en ese ancho de etiqueta. */
export function codigoLegible(codigo: string, tamano: TamanoEtiqueta): boolean {
  return (tamano.anchoMm - 2 * RELLENO_MM) / barrasCode128(codigo).modulos >= MODULO_MINIMO_MM
}

export function limitarCantidad(valor: number): number {
  if (!Number.isFinite(valor)) return 1
  return Math.min(MAX_POR_PRODUCTO, Math.max(1, Math.trunc(valor)))
}

export type EtiquetaImprimible = { clave: string; nombre: string; precio: number | null; codigo: string }

/** Repite cada producto elegido según su cantidad, en el orden del catálogo y con tope total. */
export function expandirEtiquetas(
  productos: readonly ProductoEtiquetable[],
  cantidades: Readonly<Record<string, number>>,
  max = MAX_ETIQUETAS,
): { etiquetas: EtiquetaImprimible[]; recortado: boolean } {
  const etiquetas: EtiquetaImprimible[] = []
  for (const p of productos) {
    const cantidad = cantidades[p.id]
    const codigo = cantidad ? codigoDeProducto(p) : null
    if (!codigo) continue
    for (let i = 0; i < limitarCantidad(cantidad); i++) {
      if (etiquetas.length >= max) return { etiquetas, recortado: true }
      etiquetas.push({ clave: `${p.id}-${i}`, nombre: p.nombre, precio: p.precio, codigo: codigo.valor })
    }
  }
  return { etiquetas, recortado: false }
}

/** Reparte las etiquetas en páginas: una por página en rollo, columnas × filas en hoja. */
export function paginarEtiquetas(etiquetas: readonly EtiquetaImprimible[], tamano: TamanoEtiqueta): EtiquetaImprimible[][] {
  const porPagina = tamano.hoja ? tamano.hoja.columnas * tamano.hoja.filas : 1
  const paginas: EtiquetaImprimible[][] = []
  for (let i = 0; i < etiquetas.length; i += porPagina) paginas.push(etiquetas.slice(i, i + porPagina))
  return paginas
}

export function filtrarPorTexto<T extends ProductoEtiquetable>(productos: readonly T[], texto: string): T[] {
  const q = texto.trim().toLowerCase()
  if (!q) return [...productos]
  return productos.filter((p) =>
    [p.nombre, p.sku, p.barcode].some((v) => (v ?? '').toLowerCase().includes(q)),
  )
}

function cssPagina({ anchoMm, altoMm, hoja }: TamanoEtiqueta): string {
  if (!hoja) return `width:${anchoMm}mm; height:${altoMm}mm;`
  // Medio milímetro menos que el papel: el redondeo no debe empujar una página en blanco.
  return `box-sizing:border-box; width:${hoja.anchoMm}mm; height:${hoja.altoMm - 0.5}mm; padding:${hoja.margenSuperiorMm}mm ${hoja.margenLateralMm}mm 0; display:grid; grid-template-columns:repeat(${hoja.columnas}, ${anchoMm}mm); grid-auto-rows:${altoMm}mm; column-gap:${hoja.separacionMm}mm; align-content:start;`
}

/**
 * CSS de la etiqueta y de impresión. Al imprimir se oculta toda la app y queda solo `#hc-etiquetas-impresion`, hijo
 * directo de `body`. Los márgenes de la hoja van en la página (no en `@page`) para que sirva la opción «sin márgenes».
 */
export function cssImpresion(t: TamanoEtiqueta): string {
  const papel = t.hoja ? t.hoja.papel : `${t.anchoMm}mm ${t.altoMm}mm`
  return `
.hc-etq { box-sizing:border-box; flex:none; width:${t.anchoMm}mm; height:${t.altoMm}mm; background:#fff; color:#000; padding:${RELLENO_MM}mm; display:flex; flex-direction:column; justify-content:space-between; overflow:hidden; font-size:${t.fuentePt}pt; line-height:1.15; }
.hc-etq-nombre { flex:none; font-weight:600; display:-webkit-box; -webkit-line-clamp:2; -webkit-box-orient:vertical; overflow:hidden; overflow-wrap:anywhere; }
.hc-etq-precio { flex:none; font-weight:700; font-size:1.25em; }
.hc-etq-barras { display:block; flex:1 1 0; min-height:0; width:100%; }
.hc-etq-codigo { flex:none; text-align:center; font-family:monospace; font-size:0.9em; white-space:nowrap; overflow:hidden; }
#hc-etiquetas-impresion { display:none; }
@media print {
  @page { size:${papel}; margin:0; }
  html, body { background:#fff !important; margin:0 !important; padding:0 !important; height:auto !important; min-height:0 !important; }
  body > *:not(#hc-etiquetas-impresion) { display:none !important; }
  #hc-etiquetas-impresion { display:block; }
  .hc-etq-pagina { overflow:hidden; break-inside:avoid; ${cssPagina(t)} }
  .hc-etq-pagina:not(:last-child) { break-after:page; }
}`
}
