export const RUTA_PORTADA = '/'

/**
 * Destino al terminar el ingreso con Google (orden del dueño, 2026-12-13).
 * Toda cuenta entra a la portada, sea nueva o no y tenga negocio o no: la nueva entra como compradora y,
 * si quiere vender, abre su negocio desde Mi cuenta (tarjeta «¿Tenés un negocio?») o desde «Vendé en HotClick».
 * Antes la cuenta nueva (USUARIO_FINAL sin empresa) iba directo a /registrar-negocio.
 */
export function destinoTrasGoogle(): string {
  return RUTA_PORTADA
}
