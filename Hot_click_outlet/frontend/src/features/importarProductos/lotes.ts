import { normalizarTexto } from './mapeo'
import type { ProductoImportado } from './tipos'
import { normalizarBarcode } from './validar'

/** Tope de `POST /api/productos/bulk` (ProductoController.MAX_BULK_IMPORT). */
export const TAMANO_LOTE = 200

/**
 * - `pendiente`: no se envió, o se sabe que el servidor no la creó y se puede reenviar.
 * - `creada`: confirmada por el servidor o encontrada en el catálogo.
 * - `rechazada`: el servidor la rechazó con un motivo; reenviarla igual daría lo mismo.
 * - `incierta`: se envió y no sabemos si se creó. No se reenvía sin mirar antes el catálogo.
 */
export type EstadoFila = 'pendiente' | 'creada' | 'rechazada' | 'incierta'

export type FilaEnvio = Readonly<{
  numero: number
  producto: ProductoImportado
  estado: EstadoFila
  /** Texto del servidor (rechazo de la fila). */
  motivo?: string
  /** El código de barras ya está en el catálogo del negocio: no se llegó a enviar. */
  yaExiste?: boolean
}>

export type ProductoCatalogo = Readonly<{ id: number; nombre: string; precio: number; barcode: string }>

/** Una entrada por fila de `data.filas` (contrato docs/contratos/productos-bulk.md): `fila` va en base 1. */
export type FilaBulk = Readonly<{ fila: number; estado: 'CREADO' | 'DUPLICADO' | 'ERROR'; productoId?: number; mensaje?: string }>

/** `omitidos`, `total` y `filas` solo existen con el backend de importación robusta: sin ellos se usa el texto del servidor. */
export type RespuestaBulk = Readonly<{ ok: number; errores: number; mensaje: string; omitidos?: number; total?: number; filas?: readonly FilaBulk[] }>

export type ApiImportacion = Readonly<{
  enviar: (productos: readonly ProductoImportado[]) => Promise<RespuestaBulk>
  /** Todos los productos activos del negocio. Falla si no puede leerlos completos. */
  leerCatalogo: () => Promise<ProductoCatalogo[]>
}>

export type Corte = Readonly<{
  /** `limite`: 403 (plan o permisos). `rechazo`: 4xx. `red`: sin respuesta o 5xx. `verificacion`: no se pudo leer el catálogo. */
  tipo: 'limite' | 'rechazo' | 'red' | 'verificacion'
  mensaje?: string
}>

export type ResultadoTanda = Readonly<{ filas: FilaEnvio[]; corte: Corte | null }>

/** «Fila 3: motivo. » (alta) y «[2] precioVenta: motivo; » (validación previa, índice desde 0) → índice y motivo. */
export function leerErroresDeFila(mensaje: string): Map<number, string> {
  const errores = new Map<number, string>()
  const alta = /Fila (\d+): ([\s\S]*?)(?=\s*(?:Fila \d+: |\(\d+ creados con|$))/g
  for (const [, n, motivo] of mensaje.matchAll(alta)) {
    errores.set(Number(n) - 1, motivo.trim().replace(/\.\.$/, '.'))
  }
  if (errores.size > 0) return errores
  const validacion = /\[(\d+)\] ([\s\S]*?)(?=; \[\d+\] |$)/g
  for (const [, n, motivo] of mensaje.matchAll(validacion)) {
    const i = Number(n)
    const previo = errores.get(i)
    errores.set(i, previo ? `${previo}; ${motivo.trim()}` : motivo.trim())
  }
  return errores
}

/** Clave para reconocer en el catálogo un producto que enviamos. */
function claveProducto(p: { nombre: string; precio: number; barcode: string }): string {
  const barcode = normalizarBarcode(p.barcode)
  return barcode ? `b:${barcode}` : `n:${normalizarTexto(p.nombre)}|${p.precio}`
}

/**
 * Aparta las filas cuyo código de barras ya está en el catálogo. El servidor también las rechaza (índice único por
 * negocio), pero con un mensaje genérico que no dice por qué.
 */
export function apartarExistentes(filas: readonly FilaEnvio[], catalogo: readonly ProductoCatalogo[]): FilaEnvio[] {
  const codigos = new Set(catalogo.map((p) => normalizarBarcode(p.barcode)).filter(Boolean))
  return filas.map((f) => {
    if (!codigos.has(normalizarBarcode(f.producto.barcode))) return f
    return { ...f, estado: 'rechazada', yaExiste: true }
  })
}

/**
 * Resuelve las filas inciertas comparando con el catálogo: los productos que no existían antes de importar
 * (`idsPrevios`) y que no son de una fila ya confirmada los creó el envío cortado. El resto vuelve a pendiente.
 */
export function conciliar(
  filas: readonly FilaEnvio[],
  catalogo: readonly ProductoCatalogo[],
  idsPrevios: ReadonlySet<number>,
): FilaEnvio[] {
  const nuevos = new Map<string, number>()
  for (const p of catalogo) {
    if (idsPrevios.has(p.id)) continue
    const clave = claveProducto(p)
    nuevos.set(clave, (nuevos.get(clave) ?? 0) + 1)
  }
  const tomar = (fila: FilaEnvio) => {
    const clave = claveProducto(fila.producto)
    const quedan = nuevos.get(clave) ?? 0
    if (quedan > 0) nuevos.set(clave, quedan - 1)
    return quedan > 0
  }
  for (const fila of filas) if (fila.estado === 'creada') tomar(fila)
  return filas.map((fila) => {
    if (fila.estado !== 'incierta') return fila
    return { ...fila, estado: tomar(fila) ? 'creada' : 'pendiente' }
  })
}

/** Con el detalle por fila del servidor no hay nada incierto: cada fila dice si se creó, ya existía o falló. */
function interpretarDetalle(lote: readonly FilaEnvio[], filas: readonly FilaBulk[]): FilaEnvio[] | null {
  if (filas.length !== lote.length) return null
  const porFila = new Map(filas.map((f) => [f.fila, f]))
  if (porFila.size !== lote.length) return null
  const resultado: FilaEnvio[] = []
  for (const [i, fila] of lote.entries()) {
    const detalle = porFila.get(i + 1)
    if (!detalle) return null
    if (detalle.estado === 'CREADO') resultado.push({ ...fila, estado: 'creada' })
    else if (detalle.estado === 'DUPLICADO') resultado.push({ ...fila, estado: 'rechazada', yaExiste: true })
    else resultado.push({ ...fila, estado: 'rechazada', motivo: detalle.mensaje ?? '' })
  }
  return resultado
}

function interpretarRespuesta(lote: readonly FilaEnvio[], r: RespuestaBulk): FilaEnvio[] {
  if (Array.isArray(r.filas)) {
    const exacto = interpretarDetalle(lote, r.filas)
    if (exacto) return exacto
  }
  if (r.errores === 0 && r.ok === lote.length) return lote.map((f) => ({ ...f, estado: 'creada' }))
  const motivos = leerErroresDeFila(r.mensaje)
  // El servidor solo detalla los primeros 5 errores: si faltan, no sabemos cuáles del resto se crearon.
  const completo = r.ok + r.errores === lote.length && motivos.size === r.errores
  return lote.map((fila, i) => {
    const motivo = motivos.get(i)
    if (motivo !== undefined) return { ...fila, estado: 'rechazada', motivo }
    return { ...fila, estado: completo ? 'creada' : 'incierta' }
  })
}

type ErrorHttp = { response?: { status?: number; data?: { message?: unknown } } }

function interpretarFallo(lote: readonly FilaEnvio[], error: unknown): ResultadoTanda {
  const respuesta = (error as ErrorHttp | null)?.response
  const status = respuesta?.status ?? 0
  const mensaje = typeof respuesta?.data?.message === 'string' ? respuesta.data.message : undefined
  // Sin respuesta, 408 o 5xx: el servidor pudo haber creado parte del lote (cada fila es su propia transacción).
  if (status === 0 || status === 408 || status >= 500) {
    return { filas: lote.map((f) => ({ ...f, estado: 'incierta' })), corte: { tipo: 'red' } }
  }
  if (status === 403) return { filas: [...lote], corte: { tipo: 'limite', mensaje } }
  const motivos = status === 400 && mensaje ? leerErroresDeFila(mensaje) : new Map<number, string>()
  return {
    filas: lote.map((f, i) => {
      const motivo = motivos.get(i)
      return motivo === undefined ? f : { ...f, estado: 'rechazada', motivo }
    }),
    corte: { tipo: 'rechazo', mensaje: motivos.size > 0 ? undefined : mensaje },
  }
}

const reemplazar = (filas: readonly FilaEnvio[], cambios: readonly FilaEnvio[]): FilaEnvio[] => {
  const porNumero = new Map(cambios.map((f) => [f.numero, f]))
  return filas.map((f) => porNumero.get(f.numero) ?? f)
}

const hayInciertas = (filas: readonly FilaEnvio[]) => filas.some((f) => f.estado === 'incierta')

/**
 * Lee el catálogo hasta que dos lecturas seguidas coincidan: después de un corte de red el servidor puede seguir
 * creando filas del lote, y reenviar antes de que termine las duplicaría.
 */
async function catalogoEstable(api: ApiImportacion, esperar: () => Promise<void>): Promise<ProductoCatalogo[]> {
  let previo = await api.leerCatalogo()
  for (let intento = 0; intento < 10; intento++) {
    await esperar()
    const actual = await api.leerCatalogo()
    if (actual.length === previo.length) return actual
    previo = actual
  }
  throw new Error('El catálogo sigue cambiando')
}

export type OpcionesImportacion = Readonly<{
  api: ApiImportacion
  idsPrevios: ReadonlySet<number>
  alAvanzar: (filas: FilaEnvio[]) => void
  /** Se consulta entre lotes: «Detener» deja terminar el que está en curso. */
  debeDetenerse: () => boolean
  esperar?: () => Promise<void>
  tamanoLote?: number
}>

/**
 * Envía las filas pendientes en lotes de hasta 200, uno detrás de otro. Sirve para empezar, para reintentar y para
 * continuar: solo toca lo que falta. Se corta en el primer lote que falla entero, y todo lo demás queda pendiente.
 */
export async function importarEnLotes(inicial: readonly FilaEnvio[], opciones: OpcionesImportacion): Promise<ResultadoTanda> {
  const { api, idsPrevios, alAvanzar, debeDetenerse, tamanoLote = TAMANO_LOTE } = opciones
  const esperar = opciones.esperar ?? (() => new Promise<void>((listo) => { setTimeout(listo, 3000) }))
  let filas = [...inicial]

  const resolverInciertas = async (estable: boolean): Promise<Corte | null> => {
    if (!hayInciertas(filas)) return null
    try {
      const catalogo = estable ? await catalogoEstable(api, esperar) : await api.leerCatalogo()
      filas = conciliar(filas, catalogo, idsPrevios)
      alAvanzar(filas)
      return null
    } catch {
      return { tipo: 'verificacion' }
    }
  }

  const previas = await resolverInciertas(true)
  if (previas) return { filas, corte: previas }

  // La cola se fija al empezar: una fila que vuelve a «pendiente» en esta tanda espera al próximo reintento.
  const cola = filas.filter((f) => f.estado === 'pendiente').map((f) => f.numero)
  for (let i = 0; i < cola.length; i += tamanoLote) {
    if (debeDetenerse()) break
    const numeros = new Set(cola.slice(i, i + tamanoLote))
    const lote = filas.filter((f) => numeros.has(f.numero))
    let corte: Corte | null = null
    try {
      const respuesta = await api.enviar(lote.map((f) => f.producto))
      filas = reemplazar(filas, interpretarRespuesta(lote, respuesta))
    } catch (error) {
      const fallo = interpretarFallo(lote, error)
      filas = reemplazar(filas, fallo.filas)
      corte = fallo.corte
    }
    alAvanzar(filas)
    if (corte) return { filas, corte }
    const verificacion = await resolverInciertas(false)
    if (verificacion) return { filas, corte: verificacion }
  }
  return { filas, corte: null }
}
