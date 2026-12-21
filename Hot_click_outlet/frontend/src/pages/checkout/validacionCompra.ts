import { validateAddress, validateGuestEmail, validatePhone } from './checkoutHelpers'
import { requiereDireccion } from './paquetesCompra'

export type PasoCompra = 1 | 2 | 3
export type MetodoPago = 'SINPE' | 'TARJETA' | 'EFECTIVO'
export type DatosCompra = { correo: string; telefono: string; nombre: string }
export type DireccionCompra = { provincia: string; canton: string; senas: string; distrito?: string }
export type CampoCompra = keyof DatosCompra | keyof DireccionCompra
export type ErroresCompra = Partial<Record<CampoCompra, string>>

type Traductor = (clave: string) => string

function sinVacios(errores: ErroresCompra): ErroresCompra {
  return Object.fromEntries(Object.entries(errores).filter(([, mensaje]) => mensaje)) as ErroresCompra
}

const MIN_LETRAS_NOMBRE = 3

/** Vacío → clave de "requerido"; menos de 3 letras ("A", "..") → pide el nombre completo (QA F1-007). */
export function validarNombreCompleto(nombre: string, t: Traductor, claveRequerido: string): string {
  const limpio = nombre.trim()
  if (!limpio) return t(claveRequerido)
  const letras = limpio.match(/\p{L}/gu)?.length ?? 0
  return letras < MIN_LETRAS_NOMBRE ? t('checkout.f.nombreCorto') : ''
}

export function erroresDatos(datos: DatosCompra, t: Traductor): ErroresCompra {
  return sinVacios({
    correo: validateGuestEmail(datos.correo, t),
    telefono: validatePhone(datos.telefono, t),
    nombre: validarNombreCompleto(datos.nombre, t, 'compra.datos.nombreRequerido'),
  })
}

/** Sin dirección cuando todos los paquetes se retiran en tienda. */
export function erroresDireccion(direccion: DireccionCompra, envios: Record<string, string>, t: Traductor): ErroresCompra {
  if (!requiereDireccion(envios)) return {}
  return sinVacios({
    provincia: direccion.provincia ? '' : t('compra.entrega.provinciaRequerida'),
    canton: direccion.canton ? '' : t('compra.entrega.cantonRequerido'),
    senas: validateAddress(direccion.senas, t),
  })
}

export function textoDireccion(direccion: DireccionCompra): string {
  return [direccion.senas.trim(), direccion.distrito?.trim(), direccion.canton, direccion.provincia].filter(Boolean).join(', ')
}

/** Con varios paquetes el backend devuelve `<compra>-1`; al cliente se le muestra el número de la compra. */
export function numeroCompraVisible(numeroPedido: string | undefined, cantidadPaquetes: number): string {
  if (!numeroPedido) return ''
  return cantidadPaquetes > 1 ? numeroPedido.replace(/-\d+$/, '') : numeroPedido
}
