import { parseCountry } from 'react-international-phone'
import { PHONE_FIELD_COUNTRIES } from '@/components/ui/phoneFieldCountries'
import { mapearErrorBackend } from '@/services/errorMapper'
import { PREFIJO_CR } from '@/utils/telefono'
import {
  UBICACION_INICIAL,
  erroresUbicacion,
  payloadUbicacion,
  type UbicacionDespacho,
} from './ubicacionDespachoHelpers'
import { ENVIO_PROPIO_INICIAL, errorTarifaEnvioPropio, payloadEnvioPropio, type EnvioPropioForm } from './envioPropioHelpers'

/** Mensaje genérico cuando la API no da un motivo que se pueda mostrar. */
export const ERROR_GUARDAR_BODEGA = 'No se pudo guardar la bodega.'
export const ERROR_LIMITE_BODEGAS = 'Llegaste al límite de bodegas de tu plan.'
export const ERROR_DATOS_BODEGA = 'Revisá los datos de la bodega e intentá de nuevo.'
export const TELEFONO_OBLIGATORIO = 'El teléfono es obligatorio.'
/** Mismo texto que `checkout.phoneInvalid` (es.json). */
export const TELEFONO_INVALIDO = 'Ingresá un número válido (8 dígitos)'

const CODIGO_CR = PREFIJO_CR.slice(1)
const DIGITOS_CR = 8
const MIN_DIGITOS_INTERNACIONAL = 8
const MAX_DIGITOS_E164 = 15

/** Códigos de país que ofrece PhoneField (sin `+`). */
const CODIGOS_PAIS = new Set(PHONE_FIELD_COUNTRIES.map((c) => parseCountry(c).dialCode))

/** QA-B01-1: si borran el `+506` y escriben el número, los primeros dígitos no son un código de país real. */
function tieneCodigoPaisConocido(digitos: string): boolean {
  for (let largo = 1; largo <= 3; largo++) {
    if (CODIGOS_PAIS.has(digitos.slice(0, largo))) return true
  }
  return false
}

/**
 * Validaciones de `POST /api/bodegas` (BodegaController) cuyo texto se puede mostrar tal cual.
 * Cualquier otro 400 puede traer el mensaje crudo de una excepción y no se muestra.
 */
const VALIDACIONES_API = new Set([
  'El nombre es obligatorio',
  'La dirección es obligatoria',
  'El teléfono es obligatorio',
  TELEFONO_INVALIDO,
  'La ubicación del mapa no es válida',
])

/** Valor de PhoneField (`+50600000001`, `+506 0000-0001`…) → `+` y solo dígitos; vacío si no hay número. */
export function normalizarTelefonoBodega(valor: string | null | undefined): string {
  const digitos = (valor ?? '').replace(/\D/g, '')
  return digitos ? `+${digitos}` : ''
}

/** null = válido. Costa Rica (+506): 8 dígitos locales; otro código de país (de los de PhoneField): largo E.164. */
export function validarTelefonoBodega(valor: string | null | undefined): string | null {
  const normal = normalizarTelefonoBodega(valor)
  if (!normal || normal === PREFIJO_CR) return TELEFONO_OBLIGATORIO
  const digitos = normal.slice(1)
  if (digitos.startsWith(CODIGO_CR)) {
    return digitos.length - CODIGO_CR.length === DIGITOS_CR ? null : TELEFONO_INVALIDO
  }
  if (digitos.length < MIN_DIGITOS_INTERNACIONAL || digitos.length > MAX_DIGITOS_E164) return TELEFONO_INVALIDO
  if (!tieneCodigoPaisConocido(digitos)) return TELEFONO_INVALIDO
  return null
}

/** Teléfono del perfil del negocio → valor de PhoneField; vacío si no es un número válido. */
export function telefonoSugeridoBodega(valor: string | null | undefined): string {
  const digitos = (valor ?? '').replace(/\D/g, '')
  const candidato = digitos.length === DIGITOS_CR ? `${PREFIJO_CR}${digitos}` : `+${digitos}`
  return validarTelefonoBodega(candidato) === null ? candidato : ''
}

function respuesta(err: unknown): { status?: number; data?: { error?: unknown } } | undefined {
  if (!err || typeof err !== 'object') return undefined
  return (err as { response?: { status?: number; data?: { error?: unknown } } }).response
}

/**
 * Texto para el usuario cuando falla `POST /api/bodegas`:
 * - 403 por límite de plan (`LIMIT_REACHED`): el mensaje del backend
 *   (ej. «Has alcanzado el límite de bodegas de tu plan (1/1).»).
 * - 400 de validación conocida: el mensaje del backend; otro 400: pedir que revise los datos (sin texto crudo).
 * - Resto (red, 5xx, 401, otro 403): el genérico.
 */
export function mensajeErrorGuardarBodega(err: unknown): string {
  const res = respuesta(err)
  if (res?.status === 403 && res.data?.error === 'LIMIT_REACHED') {
    return mapearErrorBackend(err, ERROR_LIMITE_BODEGAS).mensaje.trim() || ERROR_LIMITE_BODEGAS
  }
  if (res?.status === 400) {
    const limpio = mapearErrorBackend(err, '').mensaje.trim().replace(/\.$/, '')
    return VALIDACIONES_API.has(limpio) ? `${limpio}.` : ERROR_DATOS_BODEGA
  }
  return ERROR_GUARDAR_BODEGA
}

/** Textos propios de `mensajeErrorGuardarBodega` → clave i18n; los del servidor se muestran tal cual. */
const CLAVES_ERROR_GUARDAR: Record<string, string> = {
  [ERROR_GUARDAR_BODEGA]: 'errorGuardar',
  [ERROR_LIMITE_BODEGAS]: 'errorLimite',
  [ERROR_DATOS_BODEGA]: 'errorDatos',
}

export function claveErrorGuardarBodega(mensaje: string): string | undefined {
  return CLAVES_ERROR_GUARDAR[mensaje]
}

export type FormBodega = {
  nombre: string
  telefono: string
  encargado: string
  ubicacion: UbicacionDespacho
  /** Envío propio del negocio (opcional; sin él, el envío lo hace HotClick). */
  envioPropio?: EnvioPropioForm
}

export const FORM_BODEGA_INICIAL: FormBodega = {
  nombre: '',
  telefono: '',
  encargado: '',
  ubicacion: UBICACION_INICIAL,
  envioPropio: ENVIO_PROPIO_INICIAL,
}

export type SugerenciasBodega = {
  /** Teléfono del negocio ya normalizado, o vacío. */
  telefono: string
  /** El negocio todavía no tiene bodegas. */
  esPrimera: boolean
  /** Nombres de las bodegas que ya existen, para avisar si se repite. */
  nombres?: string[]
}

function nombreComparable(nombre: string): string {
  return nombre.normalize('NFD').replace(/\p{Diacritic}/gu, '').trim().replace(/\s+/g, ' ').toLowerCase()
}

/** Otra bodega ya usa este nombre, sin distinguir mayúsculas, tildes ni espacios de más. Solo se avisa. */
export function nombreBodegaRepetido(nombre: string, existentes: readonly string[]): boolean {
  const buscado = nombreComparable(nombre)
  return buscado !== '' && existentes.some((otro) => nombreComparable(otro) === buscado)
}

type PlanBodegas = Readonly<{ loaded: boolean; loadError: boolean; planNombre: string; maxBodegas: number }>

/**
 * Texto del aviso cuando el plan ya no admite otra bodega; `null` si se puede crear.
 * Sin dato seguro del plan (cargando, error o negocio sin plan) no bloquea: el servidor decide.
 */
export function avisoTopeBodegas(plan: PlanBodegas, cantidad: number): string | null {
  const { loaded, loadError, planNombre, maxBodegas } = plan
  if (!loaded || loadError || planNombre === 'Sin plan' || maxBodegas < 0 || cantidad < maxBodegas) return null
  const tope = maxBodegas === 1 ? '1 bodega' : `${maxBodegas} bodegas`
  return `Llegaste al tope de tu plan: ${tope}. Para agregar otra, cambiá de plan.`
}

/** Completa solo lo que el usuario todavía no escribió. El nombre se sugiere en la primera bodega, para no repetirlo. */
export function conSugerencias(form: FormBodega, sugerencias: SugerenciasBodega, nombreSugerido: string): FormBodega {
  // PhoneField pone el prefijo del país al montarse: eso todavía cuenta como vacío.
  const sinTelefono = validarTelefonoBodega(form.telefono) === TELEFONO_OBLIGATORIO
  return {
    ...form,
    nombre: form.nombre || (sugerencias.esPrimera ? nombreSugerido : ''),
    telefono: sinTelefono && sugerencias.telefono ? sugerencias.telefono : form.telefono,
  }
}

/** Error de cada campo del alta como clave i18n (admin.vendedor.bodega.*). Vacío = se puede guardar. */
export type ErroresAltaBodega = Partial<
  Record<'nombre' | 'telefono' | 'provincia' | 'canton' | 'direccionExacta' | 'envioPropio', string>
>

function claveErrorTelefono(telefono: string): string | undefined {
  const error = validarTelefonoBodega(telefono)
  if (!error) return undefined
  return error === TELEFONO_OBLIGATORIO ? 'telefonoObligatorio' : 'telefonoInvalido'
}

export function erroresAltaBodega(form: FormBodega): ErroresAltaBodega {
  const errores: ErroresAltaBodega = {}
  const ubicacion = erroresUbicacion(form.ubicacion)
  const telefono = claveErrorTelefono(form.telefono)
  if (!form.nombre.trim()) errores.nombre = 'nombreObligatorio'
  if (telefono) errores.telefono = telefono
  if (ubicacion.provincia) errores.provincia = 'provinciaObligatoria'
  if (ubicacion.canton) errores.canton = 'cantonObligatorio'
  if (ubicacion.direccionExacta) {
    errores.direccionExacta = form.ubicacion.direccionExacta.trim() ? 'direccionLarga' : 'direccionObligatoria'
  }
  if (errorTarifaEnvioPropio(form.envioPropio)) errores.envioPropio = 'tarifaInvalida'
  return errores
}

/** `true` si el cambio solo llena niveles vacíos: completa lo que faltaba, no reemplaza la zona del pin. */
export function soloCompletaDivision(
  anterior: { provincia: string; canton: string; distrito?: string },
  nueva: { provincia: string; canton: string; distrito?: string },
): boolean {
  return (['provincia', 'canton', 'distrito'] as const).every((nivel) => {
    const antes = anterior[nivel] ?? ''
    return antes === '' || antes === (nueva[nivel] ?? '')
  })
}

export type CampoFaltanteAltaBodega =
  | 'nombre'
  | 'telefono'
  | 'provincia'
  | 'canton'
  | 'direccionExacta'
  | 'envioPropio'

/** Campos que faltan para guardar, en el mismo orden en que aparecen en pantalla. */
export function camposFaltantesAltaBodega(form: FormBodega): CampoFaltanteAltaBodega[] {
  const errores = erroresAltaBodega(form)
  const orden: readonly CampoFaltanteAltaBodega[] = [
    'nombre', 'telefono', 'provincia', 'canton', 'direccionExacta', 'envioPropio',
  ]
  return orden.filter((campo) => Boolean(errores[campo]))
}

/** Cuerpo de `POST /api/bodegas`: nombre, ubicación de despacho y teléfono normalizado. */
export function payloadCrearBodega(form: FormBodega): Record<string, string> {
  const encargado = form.encargado.trim()
  return {
    nombreBodega: form.nombre.trim(),
    telefono: normalizarTelefonoBodega(form.telefono),
    ...payloadUbicacion(form.ubicacion),
    ...payloadEnvioPropio(form.envioPropio),
    ...(encargado ? { encargadoNombre: encargado } : {}),
  }
}
