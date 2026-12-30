export const MAX_FOTOS = 10

export type MezclaFotos = { fotos: string[]; omitidas: number }

/** Agrega las fotos nuevas a la lista más reciente (no a la de al empezar) y recorta al tope. */
export function mezclarFotos(actuales: string[], nuevas: string[], max: number = MAX_FOTOS): MezclaFotos {
  const caben = Math.max(0, max - actuales.length)
  const fotos = [...actuales, ...nuevas.slice(0, caben)]
  return { fotos, omitidas: Math.max(0, nuevas.length - caben) }
}

/** Reemplaza la foto `original` por `nueva` en la lista más reciente. Si ya se quitó, devuelve null y no la agrega. */
export function reemplazarFoto(actuales: string[], original: string, nueva: string): string[] | null {
  const idx = actuales.indexOf(original)
  if (idx === -1) return null
  return actuales.map((u, i) => (i === idx ? nueva : u))
}
