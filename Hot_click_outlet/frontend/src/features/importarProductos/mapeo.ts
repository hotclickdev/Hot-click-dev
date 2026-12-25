import { CAMPOS, CAMPOS_OBLIGATORIOS, type Campo, type Mapeo } from './tipos'

/** Minúsculas, sin tildes ni signos y con un solo espacio: «Código  de Barras» → «codigo de barras». */
export function normalizarTexto(texto: string): string {
  return texto
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, ' ')
    .trim()
}

/** Nombres de columna habituales (es/en/pt), ya normalizados y del más al menos específico. */
const ALIAS: Record<Campo, readonly string[]> = {
  barcode: ['codigo de barras', 'codigo barras', 'cod barras', 'barcode', 'bar code', 'ean13', 'ean', 'upc', 'gtin'],
  sku: ['sku', 'referencia', 'reference', 'ref', 'codigo interno', 'codigo producto', 'codigo del producto', 'codigo do produto', 'product code', 'codigo', 'code', 'cod'],
  precio: ['precio de venta', 'precio venta', 'precio', 'sale price', 'price', 'preco de venda', 'preco venda', 'preco', 'pvp', 'valor'],
  stock: ['stock', 'existencias', 'existencia', 'inventario', 'cantidad', 'quantity', 'qty', 'inventory', 'estoque', 'quantidade'],
  categoria: ['categoria', 'category', 'rubro', 'familia', 'departamento'],
  descripcion: ['descripcion', 'description', 'descricao', 'detalle', 'details', 'detalhes'],
  nombre: ['nombre del producto', 'nombre', 'producto', 'product name', 'name', 'product', 'nome do produto', 'nome', 'produto', 'articulo', 'item', 'titulo', 'title'],
}

/** El costo no es el precio de venta: nunca se sugiere como «precio» aunque lo contenga. */
const EXCLUIDOS: Partial<Record<Campo, RegExp>> = {
  precio: /\b(compra|costo|cost|custo|purchase|proveedor|oferta)\b/,
  stock: /\b(minimo|min|minimum)\b/,
}

const contienePalabras = (encabezado: string, alias: string) => ` ${encabezado} `.includes(` ${alias} `)

export function mapeoVacio(): Mapeo {
  return { nombre: null, precio: null, stock: null, sku: null, barcode: null, categoria: null, descripcion: null }
}

/**
 * Sugiere qué columna va con cada campo. Primero coincidencias exactas de todos los campos y después parciales,
 * para que «Código» no le quite la columna a «Código de barras». Cada columna se usa una sola vez.
 */
export function sugerirMapeo(encabezados: readonly string[]): Mapeo {
  const normalizados = encabezados.map(normalizarTexto)
  const mapeo = mapeoVacio()
  const usadas = new Set<number>()
  const campos = Object.keys(ALIAS) as Campo[]

  for (const coincide of [(h: string, a: string) => h === a, contienePalabras]) {
    for (const campo of campos) {
      if (mapeo[campo] !== null) continue
      for (const alias of ALIAS[campo]) {
        const i = normalizados.findIndex((h, n) => !usadas.has(n) && !EXCLUIDOS[campo]?.test(h) && coincide(h, alias))
        if (i < 0) continue
        mapeo[campo] = i
        usadas.add(i)
        break
      }
    }
  }
  return mapeo
}

/** Asigna una columna; si otro campo la tenía, ese campo queda sin columna. */
export function asignarColumna(mapeo: Mapeo, campo: Campo, columna: number | null): Mapeo {
  const nuevo = { ...mapeo }
  if (columna !== null) {
    for (const otro of CAMPOS) if (nuevo[otro] === columna) nuevo[otro] = null
  }
  nuevo[campo] = columna
  return nuevo
}

export function camposFaltantes(mapeo: Mapeo): Campo[] {
  return CAMPOS_OBLIGATORIOS.filter((campo) => mapeo[campo] === null)
}
