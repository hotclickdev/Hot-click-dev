/** Pestañas de la pantalla «Tienda» (`/apariencia` en cada panel). El orden es el que se ve. */
export const PESTANAS_TIENDA = ['negocio', 'apariencia', 'perfil'] as const
export type PestanaTienda = (typeof PESTANAS_TIENDA)[number]

type Disponibles = Readonly<{
  /** Capacidad `fiscal`: ver y editar los datos del negocio. */
  negocio: boolean
  /** `VITE_FF_TEMAS_TIENDA` encendido. */
  apariencia: boolean
}>

/** «Perfil» lo ve todo miembro; «Datos del negocio» y «Apariencia» según capacidad y interruptor. */
export function pestanasDisponibles(d: Disponibles): PestanaTienda[] {
  return PESTANAS_TIENDA.filter((p) => (p === 'negocio' ? d.negocio : p === 'apariencia' ? d.apariencia : true))
}

/** La pestaña del enlace (`?tab=`) si existe y está disponible; si no, la primera disponible. */
export function pestanaInicial(param: string | null, disponibles: readonly PestanaTienda[]): PestanaTienda {
  const pedida = disponibles.find((p) => p === param)
  return pedida ?? disponibles[0] ?? 'perfil'
}

/** Destino de las rutas viejas (`/negocio`, `/perfil`, `/opciones/negocio`…) dentro de la pantalla «Tienda». */
export function rutaTiendaConPestana(base: string, pestana: PestanaTienda): string {
  return `${base.replace(/\/+$/, '')}/apariencia?tab=${pestana}`
}
