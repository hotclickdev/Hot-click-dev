import { esRutaClaudeclick } from '@/utils/rutaPrototipo'

/**
 * Áreas de panel: consola (`/admin`, `/plataforma`), cajas (`/pos`, `/caja`) y planes de negocio. Es la ÚNICA lista de
 * «rutas de panel» para decidir qué NO debe ver quien está trabajando ahí (error y franja «Sin conexión» del comprador,
 * asistente del marketplace, métricas de visita). Si nace un panel con otro prefijo, se agrega aquí y no en cada helper.
 */
const PREFIJOS_PANEL = ['/admin', '/plataforma', '/pos', '/caja', '/emprendedor', '/pyme', '/negocio-plus', '/prototipo'] as const

/** True en rutas de panel; el resto (marketplace, tiendas, checkout) es del comprador. */
export function esRutaPanel(pathname: string): boolean {
  return PREFIJOS_PANEL.some((p) => pathname === p || pathname.startsWith(`${p}/`)) || esRutaClaudeclick(pathname)
}
