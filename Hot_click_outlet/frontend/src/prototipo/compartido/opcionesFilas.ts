/**
 * Filas del menú «Opciones» del panel PyME / Negocio Plus. Lógica pura (sin React) para poder probarla.
 *
 * Regla del dueño: Opciones no repite lo que ya está en el menú de la izquierda. El menú lateral solo existe en
 * escritorio (`md:`): en móvil no hay menú lateral, así que una fila repetida solo se oculta en escritorio
 * (`soloMovil`) y no deja la pantalla sin acceso en el teléfono.
 */
export type FilaOpcionDef = {
  seg: string
  label: string
  dataMm?: string
  /** Ya está en el menú lateral: se muestra solo en móvil (clase `md:hidden`). */
  soloMovil?: boolean
}

export type BanderasOpciones = {
  etiquetas: boolean
  apariencia: boolean
  /** `VITE_FF_COPILOTO_NEGOCIO`: apagada, «Consultas con Hot» solo muestra «muy pronto» y no se ofrece. */
  copiloto: boolean
}

/**
 * Orden de Figma 61:467.
 * - «Recolección y entrega» se quitó: está en el menú lateral y en el Menú principal (móvil).
 * - «Telegram» se movió dentro de Notificaciones (misma función: dónde recibir avisos).
 * - «Consultas con Hot» solo aparece con el copiloto encendido (apagado no funciona).
 */
export function filasOpciones(
  extras: readonly { label: string; to: string }[],
  banderas: BanderasOpciones,
): FilaOpcionDef[] {
  return [
    { seg: 'perfil', label: 'Editar perfil' },
    { seg: 'notificaciones', label: 'Notificaciones' },
    { seg: 'cobro', label: 'Mi dinero' },
    { seg: 'ayuda', label: 'Ayuda y soporte' },
    ...(banderas.copiloto ? [{ seg: 'consultas', label: 'Consultas con Hot' }] : []),
    ...extras.map((e) => ({ seg: e.to, label: e.label, soloMovil: true })),
    { seg: 'bodegas', label: 'Mis bodegas', soloMovil: true },
    ...(banderas.etiquetas ? [{ seg: 'etiquetas', label: 'Etiquetas y códigos de barras' }] : []),
    ...(banderas.apariencia ? [{ seg: 'apariencia', label: 'Apariencia de tu tienda' }] : []),
    { seg: 'negocio', label: 'Datos de tu negocio', dataMm: 'seller-opciones-negocio' },
    { seg: 'plan', label: 'Tu plan' },
  ]
}
