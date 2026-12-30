/**
 * Datos del cliente en la caja: tres modos (sin datos, con datos, factura electrónica) y la validación
 * de lo mínimo que pide el comprobante. Solo lógica pura: la pantalla vive en ComprobantePos.tsx.
 */

export type ModoComprobantePos = 'sin' | 'datos' | 'factura'

export type TipoIdentificacionPos = 'fisica' | 'juridica' | 'dimex' | 'nite' | 'extranjero'

export const TIPOS_IDENTIFICACION_POS: readonly TipoIdentificacionPos[] = ['fisica', 'juridica', 'dimex', 'nite', 'extranjero']

export type DatosComprobantePos = {
  modo: ModoComprobantePos
  /** Modo «datos»: todo opcional. */
  nombre: string
  telefono: string
  correo: string
  /** Modo «factura»: lo que exige el receptor del comprobante. */
  tipoId: TipoIdentificacionPos
  numeroId: string
  razonSocial: string
  correoFactura: string
  /** El cajero revisó el resumen antes de emitir. */
  confirmado: boolean
}

export const COMPROBANTE_POS_VACIO: DatosComprobantePos = {
  modo: 'sin',
  nombre: '',
  telefono: '',
  correo: '',
  tipoId: 'fisica',
  numeroId: '',
  razonSocial: '',
  correoFactura: '',
  confirmado: false,
}

export type ErrorCampoPos =
  | 'idRequerido' | 'idFormato' | 'nombreRequerido' | 'correoRequerido' | 'correoFormato'
  | 'telefonoFormato' | 'nombreConContacto' | 'confirmarResumen'

export type ErroresComprobantePos = Partial<Record<'numeroId' | 'razonSocial' | 'correoFactura' | 'nombre' | 'telefono' | 'correo' | 'confirmado', ErrorCampoPos>>

const CORREO = /^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/

/** Deja solo lo que cuenta: dígitos en los tipos numéricos, letras y números en «extranjero». */
export function normalizarIdentificacionPos(tipo: TipoIdentificacionPos, valor: string): string {
  if (tipo === 'extranjero') return valor.replaceAll(/[^0-9A-Za-z]/g, '').toUpperCase().slice(0, 20)
  return valor.replaceAll(/\D/g, '').slice(0, 12)
}

/** Formato de cada tipo (cédula física 9 dígitos, jurídica y NITE 10, DIMEX 11 o 12, extranjero alfanumérico). */
export function identificacionValidaPos(tipo: TipoIdentificacionPos, numero: string): boolean {
  const n = normalizarIdentificacionPos(tipo, numero)
  switch (tipo) {
    case 'fisica': return /^[1-9]\d{8}$/.test(n)
    case 'juridica': return /^\d{10}$/.test(n)
    case 'nite': return /^\d{10}$/.test(n)
    case 'dimex': return /^[1-9]\d{10,11}$/.test(n)
    default: return /^[0-9A-Z]{4,20}$/.test(n)
  }
}

/** Tipos de identificación que la API de Hacienda sabe consultar (solo números de 9 a 12 dígitos). */
export function consultableEnHacienda(tipo: TipoIdentificacionPos, numero: string): boolean {
  return tipo !== 'extranjero' && identificacionValidaPos(tipo, numero)
}

/** Muestra la identificación con guiones, solo para el resumen (1-2345-6789, 3-101-123456). */
export function formatearIdentificacionPos(tipo: TipoIdentificacionPos, numero: string): string {
  const n = normalizarIdentificacionPos(tipo, numero)
  if (tipo === 'fisica' && n.length === 9) return `${n[0]}-${n.slice(1, 5)}-${n.slice(5)}`
  if (tipo === 'juridica' && n.length === 10) return `${n[0]}-${n.slice(1, 4)}-${n.slice(4)}`
  return n
}

export function correoValidoPos(correo: string): boolean {
  return CORREO.test(correo.trim())
}

function telefonoValido(telefono: string): boolean {
  const digitos = telefono.replaceAll(/\D/g, '')
  return digitos.length >= 8 && digitos.length <= 15
}

/** Errores de lo que hay escrito. Vacío = se puede seguir. En «sin datos» nunca hay errores. */
export function validarComprobantePos(d: DatosComprobantePos): ErroresComprobantePos {
  const e: ErroresComprobantePos = {}
  if (d.modo === 'datos') {
    const hayContacto = d.telefono.trim() !== '' || d.correo.trim() !== ''
    if (hayContacto && d.nombre.trim() === '') e.nombre = 'nombreConContacto'
    if (d.correo.trim() !== '' && !correoValidoPos(d.correo)) e.correo = 'correoFormato'
    if (d.telefono.trim() !== '' && !telefonoValido(d.telefono)) e.telefono = 'telefonoFormato'
  }
  if (d.modo === 'factura') {
    if (d.numeroId.trim() === '') e.numeroId = 'idRequerido'
    else if (!identificacionValidaPos(d.tipoId, d.numeroId)) e.numeroId = 'idFormato'
    if (d.razonSocial.trim() === '') e.razonSocial = 'nombreRequerido'
    if (d.correoFactura.trim() === '') e.correoFactura = 'correoRequerido'
    else if (!correoValidoPos(d.correoFactura)) e.correoFactura = 'correoFormato'
    if (Object.keys(e).length === 0 && !d.confirmado) e.confirmado = 'confirmarResumen'
  }
  return e
}

/** Se puede cobrar: en factura hacen falta todos los obligatorios y el resumen confirmado. */
export function comprobanteListoPos(d: DatosComprobantePos): boolean {
  return Object.keys(validarComprobantePos(d)).length === 0
}

/** Lo que viaja al backend para la factura. Sin datos de más: nada de teléfono ni notas. */
export type ReceptorFacturaPos = {
  tipoIdentificacion: TipoIdentificacionPos
  identificacion: string
  nombre: string
  correo: string
}

export function receptorFacturaPos(d: DatosComprobantePos): ReceptorFacturaPos | null {
  if (d.modo !== 'factura' || !comprobanteListoPos(d)) return null
  return {
    tipoIdentificacion: d.tipoId,
    identificacion: normalizarIdentificacionPos(d.tipoId, d.numeroId),
    nombre: d.razonSocial.trim(),
    correo: d.correoFactura.trim(),
  }
}

/** Cliente a registrar (modo «datos»): solo si escribieron algo. */
export function clienteNuevoDesdeDatos(d: DatosComprobantePos): { nombre: string; telefono?: string; correo?: string } | null {
  if (d.modo !== 'datos' || !comprobanteListoPos(d)) return null
  const nombre = d.nombre.trim()
  if (nombre === '') return null
  return {
    nombre,
    ...(d.telefono.trim() !== '' ? { telefono: d.telefono.trim() } : {}),
    ...(d.correo.trim() !== '' ? { correo: d.correo.trim() } : {}),
  }
}
