import {
  MENSAJE_CEDULA,
  correoValido,
  normalizarCedula,
  tipoCedula,
  type SituacionFiscal,
} from '@/utils/fiscal'

export type TipoCedulaNegocio = 'FISICA' | 'JURIDICA'

export type FormRegistroFiscal = {
  puedeFacturar: boolean
  /** Solo cuenta si puedeFacturar: lo que se declara a HotClick (un ADMIN lo verifica). */
  regimen: Extract<SituacionFiscal, 'INSCRITO' | 'REGIMEN_SIMPLIFICADO'>
  tipoCedula: TipoCedulaNegocio
  cedula: string
  nombre: string
  actividad: string
  correo: string
  acepta: boolean
}

export const FORM_FISCAL_INICIAL: FormRegistroFiscal = {
  puedeFacturar: false,
  regimen: 'INSCRITO',
  tipoCedula: 'FISICA',
  cedula: '',
  nombre: '',
  actividad: '',
  correo: '',
  acepta: false,
}

/** Primer error del formulario (solo aplica si marcó «Puedo hacer facturas electrónicas»), o null. */
export function errorRegistroFiscal(f: FormRegistroFiscal): string | null {
  if (!f.puedeFacturar) return null
  const digitos = normalizarCedula(f.cedula)
  if (!digitos) return MENSAJE_CEDULA
  if (tipoCedula(digitos) !== f.tipoCedula) {
    return f.tipoCedula === 'FISICA'
      ? 'La cédula física tiene 9 dígitos. Revisá el tipo o el número.'
      : 'La cédula jurídica tiene 10 dígitos y empieza con 3. Revisá el tipo o el número.'
  }
  if (f.nombre.trim().length < 2) return 'Completá el nombre o razón social como aparece en Hacienda.'
  if (f.actividad.trim().length < 2) return 'Completá la actividad económica de tu negocio.'
  if (!correoValido(f.correo)) return 'Completá un correo válido para tus facturas.'
  if (!f.acepta) return 'Marcá la declaración para continuar.'
  return null
}

/** Cuerpo de POST /empresa/fiscal/inscripcion; el servidor revisa con Hacienda y un ADMIN verifica. */
export function bodyInscripcion(f: FormRegistroFiscal) {
  return {
    situacion: f.regimen,
    cedula: normalizarCedula(f.cedula) ?? f.cedula.trim(),
    nombre: f.nombre.trim(),
    actividad: f.actividad.trim(),
    correo: f.correo.trim(),
    aceptaDeclaracion: f.acepta,
  }
}

/** Lee la respuesta de GET /empresa/fiscal (con o sin sobre { data }) para precargar el formulario. */
export function formDesdeFiscal(raw: unknown): { form: FormRegistroFiscal; situacion: SituacionFiscal | null } {
  const base = raw && typeof raw === 'object' ? (raw as Record<string, unknown>) : {}
  const o = base.data && typeof base.data === 'object' ? (base.data as Record<string, unknown>) : base
  const sit = o.situacionFiscal
  const regimen = sit === 'REGIMEN_SIMPLIFICADO' ? 'REGIMEN_SIMPLIFICADO' : 'INSCRITO'
  const cedula = typeof o.cedulaFiscal === 'string' ? o.cedulaFiscal : ''
  const tipo = tipoCedula(cedula) === 'JURIDICA' ? 'JURIDICA' : 'FISICA'
  const texto = (v: unknown) => (typeof v === 'string' ? v : '')
  return {
    situacion: sit === 'INSCRITO' || sit === 'REGIMEN_SIMPLIFICADO' || sit === 'NO_INSCRITO' ? sit : null,
    form: {
      puedeFacturar: sit === 'INSCRITO' || sit === 'REGIMEN_SIMPLIFICADO',
      regimen,
      tipoCedula: tipo,
      cedula,
      nombre: texto(o.nombreFiscal),
      actividad: texto(o.actividadFiscal),
      correo: texto(o.correoFacturacion),
      // La declaración se vuelve a aceptar cada vez que se envían los datos.
      acepta: false,
    },
  }
}

/**
 * El certificado de firma y su PIN solo se piden a quien firma facturas electrónicas con Tribu:
 * puede facturar y NO está en Régimen Simplificado. Sin régimen definido (undefined/null) no se oculta.
 */
export function debeMostrarCertificadoFirma(f: { puedeFacturar: boolean; regimen?: SituacionFiscal | null }): boolean {
  return f.puedeFacturar && f.regimen !== 'REGIMEN_SIMPLIFICADO'
}
