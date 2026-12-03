/**
 * Revisión local de una foto antes de subirla (nsfwjs en un Web Worker). Falla abierto: sin WebGL, sin Worker,
 * con error del modelo o si tarda más de `TIEMPO_MAX_MS`, devuelve 'ok' y la foto se sube sin aviso.
 * El worker (TensorFlow.js + nsfwjs, chunk aparte) se crea recién al elegir la primera foto, nunca al abrir la pantalla.
 */
import { evaluarPredicciones, type ResultadoRevision } from './umbral'
import type { PedidoClasificar, RespuestaClasificar } from './clasificador.worker'

export const TIEMPO_MAX_MS = 5000
const LADO_MODELO = 224

export type WorkerClasificador = Pick<Worker, 'postMessage' | 'terminate'> & {
  onmessage: ((e: MessageEvent<RespuestaClasificar>) => void) | null
  onerror: ((e: ErrorEvent) => void) | null
}

export type DependenciasRevision = {
  crearWorker: () => WorkerClasificador
  prepararImagen: (file: File) => Promise<ImageBitmap>
  tiempoMaxMs: number
}

function crearWorkerReal(): WorkerClasificador {
  return new Worker(new URL('./clasificador.worker.ts', import.meta.url), { type: 'module', name: 'aviso-desnudez' })
}

/** 224×224 directo al decodificar (con la orientación EXIF): al worker no viaja la foto entera. */
function prepararImagenReal(file: File): Promise<ImageBitmap> {
  return createImageBitmap(file, {
    imageOrientation: 'from-image',
    resizeWidth: LADO_MODELO,
    resizeHeight: LADO_MODELO,
    resizeQuality: 'medium',
  })
}

const REAL: DependenciasRevision = { crearWorker: crearWorkerReal, prepararImagen: prepararImagenReal, tiempoMaxMs: TIEMPO_MAX_MS }

let worker: WorkerClasificador | null = null
let siguienteId = 1
const pendientes = new Map<number, (r: ResultadoRevision) => void>()

function resolverTodos(r: ResultadoRevision) {
  for (const resolver of pendientes.values()) resolver(r)
  pendientes.clear()
}

function obtenerWorker(deps: DependenciasRevision): WorkerClasificador {
  if (worker) return worker
  const w = deps.crearWorker()
  w.onmessage = (e) => {
    const resp = e.data
    const resolver = pendientes.get(resp.id)
    if (!resolver) return
    pendientes.delete(resp.id)
    resolver(resp.ok ? evaluarPredicciones(resp.predicciones) : 'ok')
  }
  w.onerror = () => {
    // El worker no cargó (chunk caído, navegador sin module workers): lo de esta sesión sube sin aviso.
    w.terminate()
    if (worker === w) worker = null
    resolverTodos('ok')
  }
  worker = w
  return w
}

export function soportaRevision(): boolean {
  return typeof Worker !== 'undefined' && typeof createImageBitmap === 'function'
}

export async function revisarAntesDeSubir(file: File, deps: DependenciasRevision = REAL): Promise<ResultadoRevision> {
  if (deps === REAL && !soportaRevision()) return 'ok'
  if (!file.type.startsWith('image/') || file.type === 'image/svg+xml') return 'ok'
  let temporizador: ReturnType<typeof setTimeout> | undefined
  try {
    const imagen = await deps.prepararImagen(file)
    const w = obtenerWorker(deps)
    const id = siguienteId++
    return await new Promise<ResultadoRevision>((resolve) => {
      pendientes.set(id, resolve)
      temporizador = setTimeout(() => {
        // Tarde: sube sin aviso. El worker sigue cargando el modelo para la próxima foto.
        pendientes.delete(id)
        resolve('ok')
      }, deps.tiempoMaxMs)
      const pedido: PedidoClasificar = { id, imagen }
      w.postMessage(pedido, [imagen])
    })
  } catch {
    return 'ok'
  } finally {
    clearTimeout(temporizador)
  }
}

/** Solo para pruebas: olvida el worker y lo pendiente. */
export function reiniciarRevisionParaPruebas() {
  worker?.terminate()
  worker = null
  pendientes.clear()
  siguienteId = 1
}
