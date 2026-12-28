export const CLAVE_PRECIO_INVALIDO = 'admin.encargos.precioInvalido'
export const CLAVE_MOTIVO_REQUERIDO = 'admin.encargos.motivoRequerido'

export function validarPrecioEncargo(precio: string): string | null {
  const limpio = precio.trim()
  if (!/^\d+$/.test(limpio)) return CLAVE_PRECIO_INVALIDO
  const n = Number(limpio)
  if (!Number.isSafeInteger(n) || n < 1) return CLAVE_PRECIO_INVALIDO
  return null
}

export function validarMotivoRechazo(motivo: string): string | null {
  if (!motivo.trim()) return CLAVE_MOTIVO_REQUERIDO
  return null
}
