import { SOPORTE_TELEFONO, SOPORTE_WA } from '@/config/soporteTelefono'

/**
 * Identidad del comerciante (art. 247 del Reglamento a la Ley N.° 7472).
 * Razón social, cédula, domicilio y cantón se completan cuando Andres los confirme.
 * No inventar esos datos.
 */
type IdentidadComerciante = {
  nombreComercial: string
  razonSocial: string | null
  cedula: string | null
  domicilio: string | null
  canton: string | null
  /** Vacío si VITE_SOPORTE_TELEFONO no está configurado: la UI oculta la fila. */
  telefono: string
  telefonoWa: string
  correo: string
  dominio: string
  sitio: string
}

export const IDENTIDAD_COMERCIANTE: IdentidadComerciante = {
  nombreComercial: 'HotClick',
  razonSocial: null,
  cedula: null,
  domicilio: null,
  canton: null,
  telefono: SOPORTE_TELEFONO,
  telefonoWa: SOPORTE_WA,
  correo: 'hotclick.cr@gmail.com',
  dominio: 'hotclick.lat',
  sitio: 'https://hotclick.lat',
}

export const POLITICAS_ACTUALIZADAS = '19 de diciembre de 2026'
export const POLITICAS_ACTUALIZADAS_ISO = '2026-12-19'

/** Fecha de actualización de las políticas en el idioma de la interfaz; en español es `POLITICAS_ACTUALIZADAS`. */
export function fechaPoliticas(idioma: string): string {
  if (idioma.startsWith('es')) return POLITICAS_ACTUALIZADAS
  return new Intl.DateTimeFormat(idioma, { day: 'numeric', month: 'long', year: 'numeric', timeZone: 'UTC' })
    .format(new Date(`${POLITICAS_ACTUALIZADAS_ISO}T00:00:00Z`))
}

/** Ley 7472 y art. 130 del Reglamento: ocho días hábiles desde el perfeccionamiento. */
export const PLAZO_RETRACTO = '8 días hábiles'
