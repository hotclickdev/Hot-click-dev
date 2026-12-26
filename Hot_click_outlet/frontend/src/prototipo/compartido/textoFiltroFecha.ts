import { type FiltroFecha, fechaCortaDia } from './pedidosFechas'

/** Texto de la etiqueta quitable del filtro de fecha activo («Últimos 7 días», «1 dic 2026 – 7 dic 2026»). */
export function textoFiltroFecha(
  filtro: FiltroFecha,
  idioma: string,
  t: (clave: string, opciones?: Record<string, unknown>) => string,
): string {
  if (filtro.atajo !== 'rango') return t(`pedidosVendedor.fecha.${filtro.atajo}`)
  if (filtro.desde && filtro.hasta) {
    return filtro.desde === filtro.hasta
      ? fechaCortaDia(filtro.desde, idioma)
      : t('pedidosVendedor.fecha.rangoDias', {
        desde: fechaCortaDia(filtro.desde, idioma),
        hasta: fechaCortaDia(filtro.hasta, idioma),
      })
  }
  if (filtro.desde) return t('pedidosVendedor.fecha.desdeSolo', { desde: fechaCortaDia(filtro.desde, idioma) })
  return t('pedidosVendedor.fecha.hastaSolo', { hasta: fechaCortaDia(filtro.hasta, idioma) })
}
