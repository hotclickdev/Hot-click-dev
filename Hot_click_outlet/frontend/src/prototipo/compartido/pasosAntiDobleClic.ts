/** Pyme: «Guardar» aparece donde estaba «Continuar»; un doble clic guardaba sin revisar el último paso. */
export const ARMADO_FINAL_MS = 600

/**
 * Solo se descarta la repetición de un doble clic (detail >= 2) que llega pegada al cambio de paso.
 * Un primer clic deliberado (detail 1) o por teclado (detail 0) siempre cuenta: antes, cualquier clic
 * en los primeros 600 ms se perdía en silencio y «Publicar producto» no respondía (QA P1-10).
 */
export function finalArmado(llegadaMs: number, ahoraMs: number, clicsSeguidos = 1): boolean {
  if (clicsSeguidos < 2) return true
  return ahoraMs - llegadaMs >= ARMADO_FINAL_MS
}
