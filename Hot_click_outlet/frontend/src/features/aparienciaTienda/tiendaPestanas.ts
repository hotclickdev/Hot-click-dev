/**
 * Pestañas de la pantalla «Tienda» (`/apariencia` en cada panel). El orden es el que se ve.
 * «Perfil» ya no es pestaña propia: el nombre de la persona es una sección de «Datos del negocio».
 * Solo existe como pestaña para quien no tiene la capacidad fiscal (no ve «Datos del negocio») y aun así edita su nombre.
 */
export const PESTANAS_TIENDA = ['negocio', 'apariencia', 'perfil'] as const
export type PestanaTienda = (typeof PESTANAS_TIENDA)[number]

type Disponibles = Readonly<{
  /** Capacidad `fiscal`: ver y editar los datos del negocio (incluye la sección «Tú (responsable)»). */
  negocio: boolean
  /** `VITE_FF_TEMAS_TIENDA` encendido. */
  apariencia: boolean
}>

export function pestanasDisponibles(d: Disponibles): PestanaTienda[] {
  return PESTANAS_TIENDA.filter((p) => (p === 'negocio' ? d.negocio : p === 'apariencia' ? d.apariencia : !d.negocio))
}

/**
 * La pestaña del enlace (`?tab=`) si está disponible; `perfil` (alias viejo) cae en `negocio` cuando existe;
 * si no, la primera disponible.
 */
export function pestanaInicial(param: string | null, disponibles: readonly PestanaTienda[]): PestanaTienda {
  const pedida = param === 'perfil' && disponibles.includes('negocio') ? 'negocio' : param
  return disponibles.find((p) => p === pedida) ?? disponibles[0] ?? 'perfil'
}

/** Destino de las rutas viejas (`/negocio`, `/perfil`, `/opciones/negocio`…) dentro de la pantalla «Tienda». */
export function rutaTiendaConPestana(base: string, pestana: PestanaTienda): string {
  return `${base.replace(/\/+$/, '')}/apariencia?tab=${pestana}`
}
