import { texto, type Fila } from './normalizar'

export type GrupoCola = { titulo: string; filas: Fila[]; fallo: boolean }
export type ChipCola = { texto: string; tono: 'alerta' | 'ok' }

/** La cola de moderación solo muestra testimonios PENDIENTE; aprobados y rechazados no vuelven a aparecer. */
export function soloPendientes(filas: Fila[]): Fila[] {
  return filas.filter((fila) => texto(fila.estado).toUpperCase() === 'PENDIENTE')
}

export function resumenColas(grupos: GrupoCola[]): { total: number; algunaFalla: boolean } {
  return {
    total: grupos.reduce((suma, grupo) => suma + grupo.filas.length, 0),
    algunaFalla: grupos.some((grupo) => grupo.fallo),
  }
}

/** Un grupo que falló al cargar no puede decir «Al día»: la cola vacía solo cuenta si la carga salió bien. */
export function chipGrupo(grupo: GrupoCola): ChipCola {
  if (grupo.fallo) return { texto: 'Error', tono: 'alerta' }
  if (grupo.filas.length > 0) return { texto: 'Revisar', tono: 'alerta' }
  return { texto: 'Al día', tono: 'ok' }
}

export function chipColas(total: number, algunaFalla: boolean): ChipCola {
  if (total > 0) return { texto: `${total} en espera`, tono: 'alerta' }
  if (algunaFalla) return { texto: 'Fallo al cargar', tono: 'alerta' }
  return { texto: 'Al día', tono: 'ok' }
}
