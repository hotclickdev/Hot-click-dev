/** Estados de la cuenta ONVO del negocio y lo que la pantalla le dice a su dueño. */
export type VistaRegistroOnvo = {
  titulo: string
  detalle: string
  /** Muestra el botón «Completar registro en ONVO». */
  accion: boolean
  tono: 'info' | 'exito' | 'aviso'
}

export function vistaRegistroOnvo(estado: string | undefined): VistaRegistroOnvo {
  switch (estado) {
    case 'ACTIVA':
      return {
        titulo: 'Registro en ONVO completo',
        detalle: 'Los cobros con tarjeta de tu tienda se reparten solos: ONVO, HotClick y tu negocio.',
        accion: false,
        tono: 'exito',
      }
    case 'EN_APROBACION':
      return {
        titulo: 'ONVO está revisando tus datos',
        detalle: 'No tenés que hacer nada. Cuando ONVO apruebe, esto cambia solo a «completo».',
        accion: false,
        tono: 'info',
      }
    case 'SUSPENDIDA':
    case 'INACTIVA':
      return {
        titulo: 'Tu cuenta en ONVO no está activa',
        detalle: 'Escribinos desde Ayuda para revisarla con ONVO.',
        accion: false,
        tono: 'aviso',
      }
    default:
      return {
        titulo: 'Completá tu registro en ONVO',
        detalle:
          'Para que los cobros con tarjeta se repartan solos (ONVO, HotClick y tu negocio) ONVO necesita verificar tus datos y la cuenta donde recibís el dinero. Lo completás vos en la página de ONVO. Al terminar, ONVO no te regresa solo: volvé a esta pantalla y se actualiza.',
        accion: true,
        tono: 'info',
      }
  }
}

/** Solo se abre un enlace de ONVO (https y dominio de ONVO), nunca cualquier URL del servidor. */
export function enlaceOnvoSeguro(url: string | null | undefined): string | null {
  if (!url) return null
  try {
    const u = new URL(url)
    const host = u.hostname.toLowerCase()
    const esOnvo = host === 'onvopay.com' || host.endsWith('.onvopay.com')
    return u.protocol === 'https:' && esOnvo ? u.toString() : null
  } catch {
    return null
  }
}
