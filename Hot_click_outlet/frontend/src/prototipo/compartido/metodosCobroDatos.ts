import {
  mapMetodoCobroApi,
  metodosCobroService,
  type MetodoCobroApi,
} from '@/services/metodosCobroService'

export type TipoMetodoCobro = 'sinpe' | 'iban' | 'tarjeta'

export type MetodoCobro = {
  id: string
  tipo: TipoMetodoCobro
  nombre: string
  mascara: string
  nota: string
  predeterminado?: boolean
  enRevision?: boolean
}

/** Demo solo si falla la carga API (offline / sin sesión). */
export const METODOS_COBRO_DEMO: readonly MetodoCobro[] = [
  {
    id: 'demo-sinpe',
    tipo: 'sinpe',
    nombre: 'SINPE Móvil',
    mascara: '••••-0000',
    nota: 'Ingreso al instante en Costa Rica',
    predeterminado: true,
  },
  {
    id: 'demo-iban',
    tipo: 'iban',
    nombre: 'Cuenta IBAN',
    mascara: 'CR21 0000 **** 4521',
    nota: 'Transferencia a tu banco',
  },
  {
    id: 'demo-tarjeta',
    tipo: 'tarjeta',
    nombre: 'Tarjeta de crédito',
    mascara: 'Visa •••• 4412',
    nota: 'Liquidación de cobros con tarjeta',
  },
]

/** @deprecated Usar METODOS_COBRO_DEMO o cargarMetodosCobro() */
export const METODOS_COBRO = METODOS_COBRO_DEMO

export const TIPOS_METODO_COBRO: ReadonlyArray<{
  tipo: TipoMetodoCobro
  titulo: string
  ayuda: string
}> = [
  { tipo: 'iban', titulo: 'Cuenta IBAN', ayuda: 'Cuenta bancaria CR…' },
]

/** IBAN sin espacios y en mayúsculas (lo que se guarda y se valida). */
export function normalizarIban(valor: string): string {
  return valor.replace(/\s+/g, '').toUpperCase()
}

/** IBAN completo en grupos de 4 para leerlo sin equivocarse: CR21 0000 1234 … */
export function formatearIban(valor: string): string {
  return normalizarIban(valor).replace(/(.{4})/g, '$1 ').trim()
}

export function mascaraDesdeDato(tipo: TipoMetodoCobro, dato: string): string {
  const limpio = dato.replace(/\s+/g, '')
  if (tipo === 'sinpe') {
    const digitos = limpio.replace(/\D/g, '')
    if (digitos.length < 4) return '••••'
    return `••••-${digitos.slice(-4)}`
  }
  if (tipo === 'iban') {
    if (limpio.length < 8) return limpio.toUpperCase()
    return `${limpio.slice(0, 4).toUpperCase()} **** ${limpio.slice(-4)}`
  }
  const digitos = limpio.replace(/\D/g, '')
  return `•••• ${digitos.slice(-4) || '0000'}`
}

export function notaPorTipo(tipo: TipoMetodoCobro): string {
  if (tipo === 'sinpe') return 'Ingreso al instante en Costa Rica'
  if (tipo === 'iban') return 'Transferencia a tu banco'
  return 'Liquidación de cobros con tarjeta'
}

export function nombrePorTipo(tipo: TipoMetodoCobro): string {
  if (tipo === 'sinpe') return 'SINPE Móvil'
  if (tipo === 'iban') return 'Cuenta IBAN'
  return 'Tarjeta'
}

export function validarDatoMetodo(tipo: TipoMetodoCobro, dato: string): string | null {
  const limpio = dato.trim()
  if (!limpio) return 'Completá el dato de la cuenta.'
  if (tipo === 'sinpe' && limpio.replace(/\D/g, '').length < 8) {
    return 'El SINPE debe tener 8 dígitos.'
  }
  if (tipo === 'iban' && limpio.replace(/\s/g, '').length < 10) {
    return 'Indicá un IBAN válido (mínimo 10 caracteres).'
  }
  if (tipo === 'tarjeta' && limpio.replace(/\D/g, '').length < 4) {
    return 'Indicá al menos los últimos 4 dígitos.'
  }
  return null
}

/** Clave legacy del prototipo; nunca es fuente de verdad si la API responde. */
export const CLAVE_LOCAL_METODOS_COBRO = 'hotclick-metodos-cobro-vendedor'

/**
 * `sin-acceso`: el servidor respondió 401/403 (p. ej. un miembro del equipo que no es el dueño).
 * `error`: cualquier otro fallo. En ninguno de los dos se muestran cuentas de ejemplo (H-75).
 */
export type FuenteMetodosCobro = 'api' | 'sin-acceso' | 'error'

export type CargaMetodosCobro = {
  fuente: FuenteMetodosCobro
  metodos: MetodoCobro[]
}

function esMetodoApi(v: unknown): v is MetodoCobroApi {
  if (!v || typeof v !== 'object') return false
  const m = v as Record<string, unknown>
  return (
    typeof m.id === 'number'
    && (m.tipo === 'sinpe' || m.tipo === 'iban' || m.tipo === 'tarjeta')
    && typeof m.nombre === 'string'
    && typeof m.mascara === 'string'
    && typeof m.nota === 'string'
  )
}

/**
 * Decide la fuente a partir del resultado del listado (puro; testeable).
 * Si la petición falla nunca se inventan cuentas: lista vacía y `sin-acceso` o `error`.
 */
export function decidirFuenteMetodosCobro(
  intento: { ok: true; data: unknown } | { ok: false; status?: number },
): CargaMetodosCobro {
  if (!intento.ok) {
    const sinAcceso = intento.status === 401 || intento.status === 403
    return { fuente: sinAcceso ? 'sin-acceso' : 'error', metodos: [] }
  }
  if (!Array.isArray(intento.data)) {
    return { fuente: 'api', metodos: [] }
  }
  return {
    fuente: 'api',
    metodos: intento.data.filter(esMetodoApi).map(mapMetodoCobroApi),
  }
}

/** Borra cache local legacy para que no compita con la API. */
export function limpiarMetodosCobroLocalLegacy(): void {
  try {
    localStorage.removeItem(CLAVE_LOCAL_METODOS_COBRO)
  } catch {
    // private mode / sin storage
  }
}

/** Lista cuentas de cobro del negocio vía API. Si falla, `fuente` dice por qué (sin datos de ejemplo). */
export async function cargarMetodosCobro(): Promise<CargaMetodosCobro> {
  try {
    const { data } = await metodosCobroService.listar()
    const carga = decidirFuenteMetodosCobro({ ok: true, data })
    if (carga.fuente === 'api') limpiarMetodosCobroLocalLegacy()
    return carga
  } catch (err) {
    return decidirFuenteMetodosCobro({ ok: false, status: estadoHttp(err) })
  }
}

function estadoHttp(err: unknown): number | undefined {
  const status = (err as { response?: { status?: unknown } } | null)?.response?.status
  return typeof status === 'number' ? status : undefined
}

export function cuentaCobroEditable(tipo: TipoMetodoCobro): boolean {
  return tipo === 'sinpe' || tipo === 'iban'
}

export async function crearMetodoCobro(tipo: TipoMetodoCobro, dato: string): Promise<MetodoCobro> {
  const { data } = await metodosCobroService.crear(tipo, dato)
  if (!esMetodoApi(data)) throw new Error('Respuesta inválida al crear método de cobro')
  limpiarMetodosCobroLocalLegacy()
  return mapMetodoCobroApi(data)
}

export async function solicitarCambioMetodoCobro(
  id: string,
  tipo: TipoMetodoCobro,
  dato: string,
): Promise<MetodoCobro> {
  const { data } = await metodosCobroService.solicitarCambio(id, tipo, dato)
  if (!esMetodoApi(data)) throw new Error('Respuesta inválida al pedir el cambio')
  return mapMetodoCobroApi(data)
}

export async function marcarMetodoPredeterminado(id: string): Promise<MetodoCobro> {
  const { data } = await metodosCobroService.marcarPredeterminado(id)
  if (!esMetodoApi(data)) throw new Error('Respuesta inválida al marcar predeterminado')
  return mapMetodoCobroApi(data)
}

/** @deprecated Preferí cargarMetodosCobro() (API). */
export function leerMetodosCobro(): MetodoCobro[] {
  return [...METODOS_COBRO_DEMO]
}
