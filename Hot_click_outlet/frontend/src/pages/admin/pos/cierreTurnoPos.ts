import type { PosTurno } from './posHelpers'

/** Efectivo que debería haber en la caja: el fondo inicial más lo cobrado en efectivo. */
export function efectivoEsperadoPos(turno: Pick<PosTurno, 'montoInicial' | 'totalEfectivo'>): number {
  return (turno.montoInicial ?? 0) + (turno.totalEfectivo ?? 0)
}

/**
 * Diferencia del cuadre (contado menos esperado). Es `null` mientras no se haya contado nada
 * (₡0 se cierra con la casilla «sin efectivo», no se compara).
 */
export function diferenciaCuadrePos(
  turno: Pick<PosTurno, 'montoInicial' | 'totalEfectivo'>,
  montoDeclarado: number,
): number | null {
  return montoDeclarado > 0 ? montoDeclarado - efectivoEsperadoPos(turno) : null
}

/** Color de la diferencia del cuadre, con tokens que se leen en claro y en oscuro. */
export function colorDiferenciaPos(diff: number): string {
  if (diff === 0) return 'var(--hc-success-text)'
  return diff > 0 ? 'var(--hc-warning)' : 'var(--hc-danger)'
}

/** Fondo y borde suaves de la caja de diferencia. */
export function tonoDiferenciaPos(diff: number): { backgroundColor: string; border: string } {
  const [fondo, borde] = diff === 0
    ? ['rgba(52,211,153,0.06)', 'rgba(52,211,153,0.2)']
    : diff > 0
      ? ['rgba(251,191,36,0.06)', 'rgba(251,191,36,0.2)']
      : ['rgba(239,68,68,0.06)', 'rgba(239,68,68,0.2)']
  return { backgroundColor: fondo, border: `1px solid ${borde}` }
}
