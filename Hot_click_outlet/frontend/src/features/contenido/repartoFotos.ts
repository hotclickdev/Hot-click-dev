/** Reparte las fotos elegidas entre las que suben y las primeras que quedaron afuera (máximo 3 avisos para no llenar la pantalla). */
export type RepartoFotos = { suben: File[]; sobran: File[] }

const MAX_AVISOS_SOBRANTES = 3

export function repartirFotos(max: number, archivos: readonly File[], cantidadActual: number): RepartoFotos {
  const espacio = max - cantidadActual
  if (espacio <= 0) return { suben: [], sobran: archivos.slice(0, MAX_AVISOS_SOBRANTES) }
  return {
    suben: archivos.slice(0, espacio),
    sobran: archivos.slice(espacio, espacio + MAX_AVISOS_SOBRANTES),
  }
}
