/** Mensaje del servidor si lo hay (texto plano, React lo escapa); si no, el texto de respaldo ya traducido. */
export function mensajeDeError(err: unknown, respaldo: string): string {
  const mensaje = (err as { response?: { data?: { message?: unknown } } } | null)?.response?.data?.message
  return typeof mensaje === 'string' && mensaje.trim() ? mensaje.trim().slice(0, 300) : respaldo
}
