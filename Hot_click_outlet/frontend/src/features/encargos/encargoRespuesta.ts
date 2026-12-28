export const MENSAJE_PRECIO_INVALIDO = 'Indicá un precio válido.'
export const MENSAJE_MOTIVO_REQUERIDO = 'Indicá el motivo del rechazo.'

export function validarPrecioEncargo(precio: string): string | null {
  const limpio = precio.trim()
  if (!/^\d+$/.test(limpio) || Number(limpio) < 1) return MENSAJE_PRECIO_INVALIDO
  return null
}

export function validarMotivoRechazo(motivo: string): string | null {
  if (!motivo.trim()) return MENSAJE_MOTIVO_REQUERIDO
  return null
}
