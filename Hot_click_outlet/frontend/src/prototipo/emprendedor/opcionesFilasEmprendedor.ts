import type { BanderasOpciones } from '../compartido/opcionesFilas'

/**
 * Filas del menú «Opciones» del panel Emprendedor (lógica pura). Mismo criterio que PyME / Plus: lo que ya está en el
 * menú lateral solo se muestra en móvil (`soloMovil`), porque el menú lateral solo existe en escritorio.
 * Quitadas: «Editar perfil», «Datos de tu negocio» y «Apariencia» (pantalla única «Tienda»), «Recolección y entrega» (menú lateral y Menú principal), «Telegram» (ahora dentro de Notificaciones) y
 * «Consultas con Hot» (en Emprendedor siempre es «muy pronto»: no funciona).
 */
export type FilaOpcionEmp = {
  /** Ruta relativa a `/emprendedor`. */
  to: string
  etiqueta: string
  clave?: string
  dataMm?: string
  soloMovil?: boolean
}

export function filasOpcionesEmprendedor(banderas: Pick<BanderasOpciones, 'etiquetas'>): FilaOpcionEmp[] {
  return [
    { to: '/opciones/notificaciones', etiqueta: 'Notificaciones', soloMovil: true },
    { to: '/opciones/cobro', etiqueta: 'Mi dinero', soloMovil: true },
    { to: '/opciones/ayuda', etiqueta: 'Ayuda y soporte', soloMovil: true },
    { to: '/opciones/equipo', etiqueta: 'Mi equipo', clave: 'admin.vendedor.opciones.filas.equipo', soloMovil: true },
    { to: '/opciones/bodegas', etiqueta: 'Mis bodegas', soloMovil: true },
    ...(banderas.etiquetas
      ? [{ to: '/etiquetas', etiqueta: 'Etiquetas y códigos de barras', clave: 'admin.vendedor.opciones.filas.etiquetas' }]
      : []),
    { to: '/opciones/plan', etiqueta: 'Tu plan', soloMovil: true },
  ]
}
