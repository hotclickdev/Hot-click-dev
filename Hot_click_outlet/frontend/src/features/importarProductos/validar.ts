import { formatMiles } from '@/utils/format'
import { normalizarTexto } from './mapeo'
import { leerNumero } from './numeros'
import type { CategoriaOpcion, Celda, FilaValidada, Mapeo, Problema, TablaArchivo } from './tipos'

/** Límites de ProductoRequestDTO. La descripción corta se guarda en 255 (ProductoDtoMapper la corta sin avisar). */
const MAX_NOMBRE = 200
const MAX_DESCRIPCION = 255
const MAX_CODIGO = 50
/** `Integer` de Java. */
const MAX_ENTERO = 2_147_483_647
/** BarcodeNormalizer descarta en silencio los códigos de menos de 4 caracteres. */
const MIN_BARCODE = 4

/** Prefijo de la fila de muestra de la plantilla en los tres idiomas: si quedó en el archivo, no se importa. */
const FILA_EJEMPLO = /^(ejemplo|example|exemplo):/i

const texto = (celda: Celda | undefined) => String(celda ?? '').trim()

/** Igual que el backend: sin espacios ni guiones. */
export const normalizarBarcode = (codigo: string) => codigo.replace(/[\s-]/g, '')

type Contexto = Readonly<{
  mapeo: Mapeo
  categorias: ReadonlyMap<string, CategoriaOpcion>
  porDefecto: CategoriaOpcion | null
}>

function validarNombre(nombre: string, errores: Problema[]) {
  if (!nombre) errores.push({ codigo: 'nombreVacio' })
  else if (FILA_EJEMPLO.test(nombre)) errores.push({ codigo: 'filaEjemplo' })
  else if (nombre.length < 2) errores.push({ codigo: 'nombreCorto' })
  else if (nombre.length > MAX_NOMBRE) errores.push({ codigo: 'nombreLargo', datos: { max: MAX_NOMBRE } })
}

function validarPrecio(celda: Celda | undefined, errores: Problema[], avisos: Problema[]): number | null {
  const crudo = texto(celda)
  if (!crudo) { errores.push({ codigo: 'precioVacio' }); return null }
  const valor = leerNumero(celda ?? '')
  if (valor === null) { errores.push({ codigo: 'precioInvalido', datos: { valor: crudo } }); return null }
  const entero = Math.round(valor)
  if (entero < 1) { errores.push({ codigo: 'precioCero' }); return null }
  if (entero > MAX_ENTERO) { errores.push({ codigo: 'precioInvalido', datos: { valor: crudo } }); return null }
  if (entero !== valor) avisos.push({ codigo: 'precioRedondeado', datos: { precio: formatMiles(entero) } })
  return entero
}

function validarStock(celda: Celda | undefined, errores: Problema[], avisos: Problema[]): number | null {
  const crudo = texto(celda)
  if (!crudo) { avisos.push({ codigo: 'stockVacio' }); return 0 }
  const valor = leerNumero(celda ?? '')
  if (valor === null || valor < 0 || !Number.isInteger(valor) || valor > MAX_ENTERO) {
    errores.push({ codigo: 'stockInvalido', datos: { valor: crudo } })
    return null
  }
  return valor
}

function validarBarcode(crudo: string, errores: Problema[]): string {
  if (!crudo) return ''
  // Excel guarda «7,44E+12» al pasar a CSV: el código real ya se perdió.
  if (/^\d+([.,]\d+)?E\+?\d+$/i.test(crudo)) {
    errores.push({ codigo: 'barcodeCientifico', datos: { valor: crudo } })
    return crudo
  }
  const codigo = normalizarBarcode(crudo)
  if (codigo.length < MIN_BARCODE) errores.push({ codigo: 'barcodeCorto', datos: { min: MIN_BARCODE } })
  else if (codigo.length > MAX_CODIGO) errores.push({ codigo: 'barcodeLargo', datos: { max: MAX_CODIGO } })
  return codigo
}

function resolverCategoria(nombre: string, ctx: Contexto, errores: Problema[], avisos: Problema[]): CategoriaOpcion | null {
  const exacta = nombre ? ctx.categorias.get(normalizarTexto(nombre)) : undefined
  if (exacta) return exacta
  if (ctx.porDefecto) {
    if (nombre) avisos.push({ codigo: 'categoriaReemplazada', datos: { valor: nombre, categoria: ctx.porDefecto.nombre } })
    return ctx.porDefecto
  }
  errores.push(nombre ? { codigo: 'categoriaDesconocida', datos: { valor: nombre } } : { codigo: 'categoriaVacia' })
  return null
}

function validarFila(numero: number, celdas: readonly Celda[], ctx: Contexto): FilaValidada {
  const errores: Problema[] = []
  const avisos: Problema[] = []
  const celda = (campo: keyof Mapeo) => {
    const i = ctx.mapeo[campo]
    return i === null ? undefined : celdas[i]
  }

  const nombre = texto(celda('nombre'))
  validarNombre(nombre, errores)
  const precio = validarPrecio(celda('precio'), errores, avisos)
  const stock = validarStock(celda('stock'), errores, avisos)
  const sku = texto(celda('sku'))
  if (sku.length > MAX_CODIGO) errores.push({ codigo: 'skuLargo', datos: { max: MAX_CODIGO } })
  const barcode = validarBarcode(texto(celda('barcode')), errores)
  const nombreCategoria = texto(celda('categoria'))
  const categoria = resolverCategoria(nombreCategoria, ctx, errores, avisos)
  const descripcion = texto(celda('descripcion'))
  if (descripcion.length > MAX_DESCRIPCION) errores.push({ codigo: 'descripcionLarga', datos: { max: MAX_DESCRIPCION } })

  const valida = errores.length === 0 && precio !== null && stock !== null && categoria !== null
  return {
    numero, nombre, precio, stock, sku, barcode, errores, avisos,
    categoria: categoria?.nombre ?? nombreCategoria,
    producto: valida ? { nombre, precio, stock, sku, barcode, categoriaId: categoria.id, descripcion } : null,
  }
}

/** Marca con error las repeticiones de un código; la primera aparición se conserva. */
function marcarDuplicados(filas: FilaValidada[], campo: 'sku' | 'barcode', codigo: string): FilaValidada[] {
  const vistas = new Map<string, number>()
  return filas.map((fila) => {
    const clave = fila[campo].toLowerCase()
    if (!clave) return fila
    const primera = vistas.get(clave)
    if (primera === undefined) {
      vistas.set(clave, fila.numero)
      return fila
    }
    return { ...fila, producto: null, errores: [...fila.errores, { codigo, datos: { valor: fila[campo], fila: primera } }] }
  })
}

/** Valida todas las filas; nunca se detiene en la primera mala. */
export function validarTabla(
  tabla: TablaArchivo,
  mapeo: Mapeo,
  categorias: readonly CategoriaOpcion[],
  categoriaPorDefecto: number | null,
): FilaValidada[] {
  const ctx: Contexto = {
    mapeo,
    categorias: new Map(categorias.map((c) => [normalizarTexto(c.nombre), c])),
    porDefecto: categorias.find((c) => c.id === categoriaPorDefecto) ?? null,
  }
  const filas = tabla.filas.map(({ numero, celdas }) => validarFila(numero, celdas, ctx))
  return marcarDuplicados(marcarDuplicados(filas, 'sku', 'skuDuplicado'), 'barcode', 'barcodeDuplicado')
}
