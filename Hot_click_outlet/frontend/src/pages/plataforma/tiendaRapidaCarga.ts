export type FalloCarga = 'enlace' | 'red'

/** 404, 409 o 410 son estados del enlace; sin conexión, un 500 u otro fallo deja reintentar. */
export function falloCarga(err: unknown): FalloCarga {
  const status = err && typeof err === 'object' && 'response' in err
    ? (err as { response?: { status?: unknown } }).response?.status
    : undefined
  return status === 404 || status === 409 || status === 410 ? 'enlace' : 'red'
}

/** Algo antes de la @, dominio con punto y sin espacios; se recorta como al enviar. */
export function correoValido(correo: string): boolean {
  return /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(correo.trim())
}
