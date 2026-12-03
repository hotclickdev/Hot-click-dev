/**
 * Sustituto de `@tensorflow/tfjs` solo para nsfwjs (ver `aliasNsfwjs` en vite.config.ts). El paquete completo
 * trae converter, data y el backend CPU; acá va lo justo para un modelo de capas en WebGL: core + layers.
 * Sin backend WASM: pediría 'wasm-unsafe-eval' en la CSP.
 */
import '@tensorflow/tfjs-core/dist/public/chained_ops/register_all_chained_ops'
import '@tensorflow/tfjs-backend-webgl'

export * from '@tensorflow/tfjs-core'
export { loadLayersModel, model } from '@tensorflow/tfjs-layers'

/** El modelo MobileNetV2 de nsfwjs es de capas; un modelo de grafo no se usa ni se empaqueta. */
export function loadGraphModel(): never {
  throw new Error('loadGraphModel no está incluido en el aviso de desnudez')
}
