/**
 * Worker del aviso de desnudez: corre nsfwjs (MobileNetV2) con TensorFlow.js en WebGL, fuera del hilo de la UI.
 * La foto llega como ImageBitmap de 224 px y no sale de acá: no hay ninguna petición con la imagen.
 * El modelo se baja una vez de nuestro dominio y queda en IndexedDB para las siguientes visitas.
 */
import * as tf from '@tensorflow/tfjs-core'
import { load, type NSFWJS } from 'nsfwjs/core'
import type { Prediccion } from './umbral'

const URL_MODELO = '/assets/modelos/nsfwjs-4.4.0/mobilenet_v2/model.json'
const CLAVE_INDEXEDDB = 'indexeddb://hc-nsfwjs-4.4.0-mobilenet_v2'
const OPCIONES = { size: 224, type: 'layers' }

export type PedidoClasificar = { id: number; imagen: ImageBitmap }
export type RespuestaClasificar =
  | { id: number; ok: true; predicciones: Prediccion[] }
  | { id: number; ok: false }

type Contexto = {
  onmessage: ((e: MessageEvent<PedidoClasificar>) => void) | null
  postMessage: (msg: RespuestaClasificar) => void
}
const ctx = self as unknown as Contexto

let modelo: Promise<NSFWJS> | null = null

async function cargarModelo(): Promise<NSFWJS> {
  // Solo WebGL: sin él (celular viejo, sin OffscreenCanvas) no hay aviso. Nunca CPU ni WASM.
  if (!(await tf.setBackend('webgl'))) throw new Error('sin WebGL')
  await tf.ready()
  try {
    return await load(CLAVE_INDEXEDDB, OPCIONES)
  } catch {
    const red = await load(URL_MODELO, OPCIONES)
    // Guardar es opcional: si IndexedDB falla (modo privado), la próxima vez se baja de nuevo.
    const interno = (red as unknown as { model?: { save?: (url: string) => Promise<unknown> } }).model
    await interno?.save?.(CLAVE_INDEXEDDB).catch(() => undefined)
    return red
  }
}

ctx.onmessage = (e) => {
  const { id, imagen } = e.data
  modelo ??= cargarModelo()
  modelo
    .then(async (red) => {
      const pixeles = tf.browser.fromPixels(imagen)
      try {
        return await red.classify(pixeles)
      } finally {
        pixeles.dispose()
      }
    })
    .then((predicciones) => ctx.postMessage({ id, ok: true, predicciones }))
    .catch(() => {
      modelo = null
      ctx.postMessage({ id, ok: false })
    })
    .finally(() => imagen.close())
}
