import type { Vitrina } from './useVitrinaEditable'

export type EnvioTextos = {
  nombre: string
  descripcion: string
}

/**
 * Mezcla lo guardado sobre el estado actual de la vitrina: toca solo descRaw,
 * y el nombre recortado con su inicial solo si no cambió desde el envío, para
 * no borrar una foto subida ni un texto escrito mientras se guardaba.
 */
export function vitrinaTrasGuardar(prev: Vitrina, envio: EnvioTextos): Vitrina {
  const nombreIgual = prev.nombre === envio.nombre
  const nombre = nombreIgual ? envio.nombre.trim() : prev.nombre
  return {
    ...prev,
    descRaw: envio.descripcion,
    nombre,
    inicial: nombreIgual ? inicialDe(nombre) : prev.inicial,
  }
}

export function inicialDe(nombre: string): string {
  return (nombre.trim() || 'T').slice(0, 1).toUpperCase()
}
