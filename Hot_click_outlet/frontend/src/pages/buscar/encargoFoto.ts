import { telefonoSolicitudFoto } from './solicitudDesdeFoto'

/** Negocio sugerido: solo datos de vitrina (el backend no manda contacto). */
export type NegocioSugerido = {
  slug: string
  nombre: string
  logoUrl: string | null
  categoria: string | null
}

/** Bloque `encargos` de search-by-image. Solo llega con el interruptor encendido. */
export type EncargosFoto = {
  avisarNegocios: boolean
  maxNegocios: number
  negocios: NegocioSugerido[]
}

export const DESCRIPCION_MIN = 5
export const DESCRIPCION_MAX = 1000
const CANTIDAD_MAX = 1000
const PRESUPUESTO_MAX = 100_000_000
const MAX_NEGOCIOS = 3
const CORREO = /^[^@\s<>"']{1,64}@[a-z0-9-]{1,63}(?:\.[a-z0-9-]{1,63}){1,4}$/i

function texto(valor: unknown): string {
  return typeof valor === 'string' ? valor.trim() : ''
}

export function leerEncargos(valor: unknown): EncargosFoto | null {
  if (!valor || typeof valor !== 'object') return null
  const bloque = valor as Record<string, unknown>
  const lista = Array.isArray(bloque.negocios) ? (bloque.negocios as unknown[]) : []
  const negocios = lista
    .filter((n): n is Record<string, unknown> => Boolean(n) && typeof n === 'object')
    .map((n) => ({
      slug: texto(n.slug),
      nombre: texto(n.nombre) || texto(n.slug),
      logoUrl: texto(n.logoUrl) || null,
      categoria: texto(n.categoria) || null,
    }))
    .filter((n) => n.slug !== '')
  return {
    avisarNegocios: bloque.avisarNegocios === true,
    maxNegocios: Math.min(Number(bloque.maxNegocios) || MAX_NEGOCIOS, MAX_NEGOCIOS),
    negocios,
  }
}

export type FormEncargo = {
  descripcion: string
  cantidad: string
  presupuesto: string
  correo: string
  telefono: string
  aceptaPrivacidad: boolean
}

export type CampoEncargo = keyof FormEncargo

/** Entero positivo a partir de lo que se escribió («₡17.500» → 17500). Vacío = null; sin dígitos o fuera de rango = NaN. */
export function enteroOpcional(valor: string, max: number): number | null {
  if (valor.trim() === '') return null
  // Los montos son colones enteros: los decimales («17500,50») y los signos no se adivinan.
  const limpio = valor.replace(/[₡\s]/g, '')
  if (!/^\d{1,3}(?:[.,]\d{3})+$|^\d+$/.test(limpio)) return Number.NaN
  const n = Number(limpio.replace(/[.,]/g, ''))
  return n >= 1 && n <= max ? n : Number.NaN
}

export const cantidadDe = (valor: string) => enteroOpcional(valor, CANTIDAD_MAX)
export const presupuestoDe = (valor: string) => enteroOpcional(valor, PRESUPUESTO_MAX)

/** Campos con problema, en el orden en que aparecen. Mismas reglas que valida el backend. */
export function erroresEncargo(f: FormEncargo, tieneSesion: boolean): CampoEncargo[] {
  const errores: CampoEncargo[] = []
  const largo = f.descripcion.trim().length
  if (largo < DESCRIPCION_MIN || largo > DESCRIPCION_MAX) errores.push('descripcion')
  if (Number.isNaN(cantidadDe(f.cantidad))) errores.push('cantidad')
  if (Number.isNaN(presupuestoDe(f.presupuesto))) errores.push('presupuesto')
  if (!tieneSesion) {
    const correo = f.correo.trim()
    const telefono = f.telefono.trim()
    if (correo === '' ? telefono === '' : !CORREO.test(correo)) errores.push('correo')
    if (telefono !== '' && !telefonoSolicitudFoto(telefono)) errores.push('telefono')
  }
  if (!f.aceptaPrivacidad) errores.push('aceptaPrivacidad')
  return errores
}
