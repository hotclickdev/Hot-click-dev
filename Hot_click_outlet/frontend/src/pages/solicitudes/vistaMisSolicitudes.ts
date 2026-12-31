/** Qué pinta «Mis solicitudes» según el estado de sus dos consultas (búsquedas y garantías). */
export type VistaMisSolicitudes =
  | 'cargando'
  | 'error'
  | 'detalle'
  | 'noEncontrada'
  | 'garantias'
  | 'vacio'
  | 'lista'

/** Consultas que puede necesitar reintentar la pantalla. */
export type FalloCarga = 'busquedas' | 'garantias'

export type EstadoCargaMisSolicitudes = {
  tab: 'busquedas' | 'garantias'
  idSolicitud: string | null
  hayDetalle: boolean
  cargandoBusquedas: boolean
  /** La consulta de búsquedas terminó en error (con o sin datos de una carga anterior). */
  errorBusquedas: boolean
  /** La primera carga de búsquedas respondió y hay datos guardados. */
  datosBusquedas: boolean
  sinBusquedas: boolean
  cargandoGarantias: boolean
  errorGarantias: boolean
  datosGarantias: boolean
  sinGarantias: boolean
}

export type DecisionMisSolicitudes = { vista: VistaMisSolicitudes; fallos: FalloCarga[] }

const CARGANDO: DecisionMisSolicitudes = { vista: 'cargando', fallos: [] }

/**
 * La pestaña de garantías depende solo de garantías; la de búsquedas y el detalle, de búsquedas. Un fallo
 * de red nunca termina en «Sin solicitudes» ni en «No encontramos esa solicitud»: con datos guardados se
 * siguen mostrando y sin datos, un aviso para reintentar solo lo que falló. El estado vacío general exige
 * que las dos consultas hayan respondido bien y sin datos; si búsquedas respondió vacía pero garantías
 * falló sin datos, tampoco se pinta una lista que parecería vacía.
 */
export function vistaMisSolicitudes(e: EstadoCargaMisSolicitudes): DecisionMisSolicitudes {
  if (e.tab === 'garantias') {
    if (e.cargandoGarantias) return CARGANDO
    if (e.errorGarantias && !e.datosGarantias) return { vista: 'error', fallos: ['garantias'] }
    return { vista: 'garantias', fallos: [] }
  }
  if (e.idSolicitud) {
    if (e.cargandoBusquedas) return CARGANDO
    if (e.errorBusquedas && (!e.datosBusquedas || !e.hayDetalle)) return { vista: 'error', fallos: ['busquedas'] }
    return e.hayDetalle ? { vista: 'detalle', fallos: [] } : { vista: 'noEncontrada', fallos: [] }
  }
  if (e.cargandoBusquedas || e.cargandoGarantias) return CARGANDO
  if (e.errorBusquedas && !e.datosBusquedas) {
    const fallos: FalloCarga[] = ['busquedas']
    if (e.errorGarantias && !e.datosGarantias) fallos.push('garantias')
    return { vista: 'error', fallos }
  }
  if (!e.errorBusquedas && !e.errorGarantias && e.sinBusquedas && e.sinGarantias) return { vista: 'vacio', fallos: [] }
  if (!e.errorBusquedas && e.sinBusquedas && e.errorGarantias && !e.datosGarantias) return { vista: 'error', fallos: ['garantias'] }
  return { vista: 'lista', fallos: [] }
}
