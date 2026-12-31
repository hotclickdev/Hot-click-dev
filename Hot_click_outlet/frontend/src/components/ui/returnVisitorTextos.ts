import type { TFunction } from 'i18next'

/** Textos del aviso «Bienvenido de vuelta» en el idioma de la interfaz (QA H-82: antes salían siempre en español). */
export function textosVuelta(t: TFunction, dias: number, conPedido: boolean, cantidad: number) {
  let greeting = t('comprador.app.vuelta.dias', { count: dias })
  if (dias === 0) greeting = t('comprador.app.vuelta.hoy')
  else if (dias === 1) greeting = t('comprador.app.vuelta.ayer')
  return {
    greeting,
    detalle: t(conPedido ? 'comprador.app.vuelta.enPedido' : 'comprador.app.vuelta.enFavoritos', { count: cantidad }),
    enlace: t(conPedido ? 'comprador.app.vuelta.verPedido' : 'comprador.app.vuelta.verFavoritos'),
    cerrar: t('comprador.app.vuelta.cerrar'),
  }
}
