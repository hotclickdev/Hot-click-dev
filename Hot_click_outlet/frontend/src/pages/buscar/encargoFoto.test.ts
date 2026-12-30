import { describe, expect, it } from 'vitest'
import en from '@/i18n/locales/en.json'
import es from '@/i18n/locales/es.json'
import pt from '@/i18n/locales/pt.json'
import { leerRespuestaFoto } from './busquedaFoto'
import { cantidadDe, erroresEncargo, leerEncargos, presupuestoDe, type FormEncargo } from './encargoFoto'

const VALIDO: FormEncargo = { descripcion: 'Silla verde', cantidad: '', presupuesto: '', correo: 'a@b.cr', telefono: '', aceptaPrivacidad: true }

describe('leerEncargos', () => {
  it('sin bloque queda null: la página usa la solicitud de siempre', () => {
    expect(leerEncargos(undefined)).toBeNull()
    expect(leerRespuestaFoto({ productos: [] }).encargos).toBeNull()
  })

  it('normaliza negocios, descarta los que no tienen slug y nunca pasa de 3 avisos', () => {
    const r = leerEncargos({ avisarNegocios: true, maxNegocios: 50, negocios: [{ slug: 'casa-luna', nombre: 'Casa Luna' }, { nombre: 'sin slug' }, null] })
    expect(r).toEqual({ avisarNegocios: true, maxNegocios: 3, negocios: [{ slug: 'casa-luna', nombre: 'Casa Luna', logoUrl: null, categoria: null }] })
  })

  it('avisar queda apagado si el backend no lo dice expresamente', () => {
    expect(leerEncargos({ negocios: [] })?.avisarNegocios).toBe(false)
  })
})

describe('confianza', () => {
  it('solo BAJA pide el aviso de «parecidos, no exactos»', () => {
    expect(leerRespuestaFoto({ confianza: 'BAJA' }).bajaConfianza).toBe(true)
    expect(leerRespuestaFoto({ confianza: 'ALTA' }).bajaConfianza).toBe(false)
    expect(leerRespuestaFoto({}).bajaConfianza).toBe(false)
  })

  it('una similitud sin medir no se muestra como muy parecida', () => {
    expect(leerRespuestaFoto({ productos: [{ id: 1, nombre: 'x', similarity: null }] }).productos[0].similitud).toBe(0)
  })
})

describe('números del formulario', () => {
  it('acepta colones con separador y rechaza decimales, signos y fuera de rango', () => {
    expect(presupuestoDe('₡17.500')).toBe(17500)
    expect(presupuestoDe('17 500')).toBe(17500)
    expect(presupuestoDe('')).toBeNull()
    for (const malo of ['17500,50', '-5', 'abc', '0', '999999999']) expect(presupuestoDe(malo), malo).toBeNaN()
    expect(cantidadDe('2')).toBe(2)
    expect(cantidadDe('1001')).toBeNaN()
  })
})

describe('erroresEncargo', () => {
  it('un encargo completo no tiene errores', () => {
    expect(erroresEncargo(VALIDO, false)).toEqual([])
    expect(erroresEncargo({ ...VALIDO, correo: '', telefono: '0000 0000' }, false)).toEqual([])
  })

  it('el invitado necesita contacto; con cuenta no se le pide', () => {
    expect(erroresEncargo({ ...VALIDO, correo: '' }, false)).toEqual(['correo'])
    expect(erroresEncargo({ ...VALIDO, correo: '' }, true)).toEqual([])
    expect(erroresEncargo({ ...VALIDO, correo: 'roto@' }, false)).toEqual(['correo'])
    expect(erroresEncargo({ ...VALIDO, telefono: '123' }, false)).toEqual(['telefono'])
  })

  it('sin aceptar la privacidad no sale, ni con cuenta', () => {
    expect(erroresEncargo({ ...VALIDO, aceptaPrivacidad: false }, true)).toEqual(['aceptaPrivacidad'])
  })
})

describe('textos', () => {
  const claves = (o: object, base = ''): string[] =>
    Object.entries(o).flatMap(([k, v]) => (typeof v === 'object' && v ? claves(v as object, `${base}${k}.`) : [`${base}${k}`]))

  it('las mismas claves en es, en y pt', () => {
    const base = claves(es.encargoFoto).sort()
    expect(claves(en.encargoFoto).sort()).toEqual(base)
    expect(claves(pt.encargoFoto).sort()).toEqual(base)
  })

  it('cada campo que puede fallar tiene su mensaje', () => {
    for (const campo of Object.keys(VALIDO)) expect(es.encargoFoto.errores).toHaveProperty(campo)
  })
})
