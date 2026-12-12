import type { TFunction } from 'i18next'

/** Textos del aviso de visitante recurrente en el idioma activo (H-82: antes estaban fijos en español). */
export function textosAvisoVuelta(t: TFunction, days: number, conPedido: boolean, cantidad: number) {
  let saludo = t('avisoVuelta.volvisteDias', { count: days })
  if (days === 0) saludo = t('avisoVuelta.bienvenida')
  else if (days === 1) saludo = t('avisoVuelta.volvisteAyer')
  return {
    saludo,
    detalle: t(conPedido ? 'avisoVuelta.enPedido' : 'avisoVuelta.enFavoritos', { count: cantidad }),
    enlace: t(conPedido ? 'avisoVuelta.verPedido' : 'avisoVuelta.verFavoritos'),
  }
}
