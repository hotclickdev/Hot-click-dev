/**
 * Sustituto de `buffer` solo para nsfwjs: lo usa para decodificar los modelos empaquetados en base64,
 * que no usamos (el modelo se baja de /assets/modelos). Así no se empaqueta el polyfill de Node.
 */
export const Buffer = {
  from(): never {
    throw new Error('Buffer no está disponible en el aviso de desnudez')
  },
}
