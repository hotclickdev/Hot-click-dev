/** True si el encabezado Authorization lleva un token de «Ver como el negocio» (claim `impersonando`). */
export function esTokenSoporte(authorization: unknown): boolean {
  if (typeof authorization !== 'string') return false
  try {
    const payload = authorization.replace(/^Bearer /, '').split('.')[1]
    const claims = JSON.parse(atob(payload.replaceAll('-', '+').replaceAll('_', '/'))) as { impersonando?: unknown }
    return claims.impersonando === true
  } catch {
    return false
  }
}
