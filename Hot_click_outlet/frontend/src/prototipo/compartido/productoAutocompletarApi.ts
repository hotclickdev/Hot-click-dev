import api from '@/services/api'

/** Ruta del contrato (el cliente `api` ya antepone `/api`). Un solo lugar para ajustarla. */
export const RUTA_AUTOCOMPLETAR_PRODUCTO = '/productos/autocompletar'

export type ConfianzaSugerencia = 'alta' | 'media' | 'baja'

export type SugerenciaProducto = Readonly<{
  nombre: string
  descripcionCorta: string
  descripcionLarga: string
  categoriaSugerida: string | null
  ocasionesSugeridas: string[]
  etiquetas: string[]
  confianza: ConfianzaSugerencia
}>

export type ErrorAutocompletar = 'limite' | 'fallo'

/** Lista cerrada de ocasiones del contrato con el servidor; cualquier otro valor se descarta. */
export const OCASIONES_SUGERIDAS = [
  'regalar', 'celebrar', 'antojo', 'para-mama', 'para-papa', 'con-amor',
  'aventura', 'cuidarme', 'fiesta-en-casa', 'hogar-nuevo', 'mascotas', 'para-hoy',
] as const

function texto(v: unknown): string {
  return typeof v === 'string' ? v : ''
}

function lista(v: unknown, max: number): string[] {
  return Array.isArray(v) ? v.filter((x): x is string => typeof x === 'string').slice(0, max) : []
}

/** Normaliza la respuesta: todo es texto plano, nunca HTML interpretado. */
export function normalizarSugerencia(data: unknown): SugerenciaProducto {
  const d = (data && typeof data === 'object' ? data : {}) as Record<string, unknown>
  const conf = d.confianza === 'alta' || d.confianza === 'media' ? d.confianza : 'baja'
  return {
    nombre: texto(d.nombre).trim(),
    descripcionCorta: texto(d.descripcionCorta).trim(),
    descripcionLarga: texto(d.descripcionLarga).trim(),
    categoriaSugerida: texto(d.categoriaSugerida).trim() || null,
    ocasionesSugeridas: lista(d.ocasionesSugeridas, Number.MAX_SAFE_INTEGER)
      .filter((o) => (OCASIONES_SUGERIDAS as readonly string[]).includes(o))
      .slice(0, 3),
    etiquetas: lista(d.etiquetas, 8),
    confianza: conf,
  }
}

export async function autocompletarProducto(imagen: File, precioVenta?: string): Promise<SugerenciaProducto> {
  const fd = new FormData()
  fd.append('imagen', imagen)
  const precio = (precioVenta ?? '').trim()
  if (precio && Number(precio) > 0) fd.append('precioVenta', precio)
  const res = await api.post(RUTA_AUTOCOMPLETAR_PRODUCTO, fd, { timeout: 60000 })
  return normalizarSugerencia(res.data)
}

/** 429 = cupo diario; cualquier otro fallo (400/403/502/red) = completar a mano. */
export function tipoErrorAutocompletar(err: unknown): ErrorAutocompletar {
  const status = (err as { response?: { status?: number } } | null)?.response?.status
  return status === 429 ? 'limite' : 'fallo'
}

export type CamposAutocompletables = Readonly<{ nombre: string; descripcion: string }>

/** Solo devuelve los campos que el negocio dejó vacíos; nunca pisa lo escrito. */
export function camposARellenar(
  actual: CamposAutocompletables,
  s: SugerenciaProducto,
): Partial<Record<keyof CamposAutocompletables, string>> {
  const patch: Partial<Record<keyof CamposAutocompletables, string>> = {}
  if (!actual.nombre.trim() && s.nombre) patch.nombre = s.nombre
  const desc = s.descripcionLarga || s.descripcionCorta
  if (!actual.descripcion.trim() && desc) patch.descripcion = desc
  return patch
}
