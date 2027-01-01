export type SesionAbierta = {
  id: number
  dispositivo: string | null
  ultimaActividad: string
  actual: boolean
}

/** La respuesta del servidor ya viene sin el sobre `{ success, data }`; se descarta lo que no tenga forma de sesión. */
export function sesionesDe(data: unknown): SesionAbierta[] {
  if (!Array.isArray(data)) return []
  return data.filter((s): s is SesionAbierta =>
    typeof s === 'object' && s !== null && typeof (s as SesionAbierta).id === 'number')
}

/** Fecha y hora de Costa Rica en el idioma de la persona; cadena vacía si no se entiende. */
export function fechaSesion(iso: string, idioma: string): string {
  const fecha = new Date(iso)
  if (Number.isNaN(fecha.getTime())) return ''
  return new Intl.DateTimeFormat(idioma, { dateStyle: 'medium', timeStyle: 'short', timeZone: 'America/Costa_Rica' }).format(fecha)
}
