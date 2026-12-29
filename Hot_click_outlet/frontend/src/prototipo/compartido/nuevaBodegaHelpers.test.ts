import { beforeEach, describe, expect, it, vi } from 'vitest'
import { crearBodegaVendedor } from './bodegasVendedorApi'
import {
  ERROR_DATOS_BODEGA,
  ERROR_GUARDAR_BODEGA,
  ERROR_LIMITE_BODEGAS,
  FORM_BODEGA_INICIAL,
  MENSAJE_NOMBRE_OBLIGATORIO,
  NOMBRE_BODEGA_SUGERIDO,
  TELEFONO_INVALIDO,
  TELEFONO_OBLIGATORIO,
  erroresFormularioBodega,
  formBodegaInicial,
  formularioBodegaValido,
  mensajeErrorGuardarBodega,
  normalizarTelefonoBodega,
  payloadCrearBodega,
  telefonoSugeridoBodega,
  validarPasoBodega,
  validarTelefonoBodega,
  type FormBodega,
} from './nuevaBodegaHelpers'
import { MENSAJE_UBICACION_INCOMPLETA } from './ubicacionDespachoHelpers'

const FORM_COMPLETO: FormBodega = {
  nombre: ' Bodega Central ',
  telefono: '+506 0000-0000',
  encargado: '',
  ubicacion: {
    provincia: 'San José',
    canton: 'Escazú',
    direccionExacta: 'Frente al parque',
    permiteRetiroCliente: false,
  },
}

const create = vi.hoisted(() => vi.fn())
vi.mock('@/services/orderService', () => ({
  warehouseService: { create: (body: unknown) => create(body), getAll: vi.fn() },
}))

function errorHttp(status: number, data: unknown) {
  return Object.assign(new Error(`HTTP ${status}`), { response: { status, data } })
}

describe('validarTelefonoBodega', () => {
  it('vacío o solo el prefijo de PhoneField → obligatorio', () => {
    expect(validarTelefonoBodega('')).toBe(TELEFONO_OBLIGATORIO)
    expect(validarTelefonoBodega(undefined)).toBe(TELEFONO_OBLIGATORIO)
    expect(validarTelefonoBodega('+506')).toBe(TELEFONO_OBLIGATORIO)
    expect(validarTelefonoBodega('+506 ')).toBe(TELEFONO_OBLIGATORIO)
  })

  it('Costa Rica: exige exactamente 8 dígitos locales', () => {
    expect(validarTelefonoBodega('+50600000002')).toBeNull()
    expect(validarTelefonoBodega('+506 0000-0002')).toBeNull()
    expect(validarTelefonoBodega('+5060000000')).toBe(TELEFONO_INVALIDO)
    expect(validarTelefonoBodega('+506000000002')).toBe(TELEFONO_INVALIDO)
  })

  it('otro código de país: largo E.164 (8 a 15 dígitos)', () => {
    expect(validarTelefonoBodega('+12025550123')).toBeNull()
    expect(validarTelefonoBodega('+1202')).toBe(TELEFONO_INVALIDO)
    expect(validarTelefonoBodega('+1234567890123456')).toBe(TELEFONO_INVALIDO)
  })

  it('QA-B01-1: sin el +506 los primeros dígitos no son un código de país → inválido', () => {
    expect(validarTelefonoBodega('+00000002')).toBe(TELEFONO_INVALIDO)
    expect(validarTelefonoBodega('+0000-0002')).toBe(TELEFONO_INVALIDO)
    expect(validarTelefonoBodega('+2222333344')).toBe(TELEFONO_INVALIDO)
    expect(validarTelefonoBodega('+34612345678')).toBeNull()
    expect(validarTelefonoBodega('+50760001234')).toBeNull()
    expect(validarTelefonoBodega('+525512345678')).toBeNull()
  })
})

describe('normalizarTelefonoBodega', () => {
  it('deja + y dígitos (cabe en la columna de 20)', () => {
    expect(normalizarTelefonoBodega('+506 0000-0002')).toBe('+50600000002')
    expect(normalizarTelefonoBodega('  ')).toBe('')
  })
})

describe('validarPasoBodega', () => {
  it('en el paso nombre pide el nombre', () => {
    expect(validarPasoBodega('nombre', FORM_BODEGA_INICIAL)).toBe(MENSAJE_NOMBRE_OBLIGATORIO)
    expect(validarPasoBodega('nombre', { ...FORM_BODEGA_INICIAL, nombre: 'B1' })).toBeNull()
  })

  it('bloquea el paso ubicación si falta provincia, cantón o dirección', () => {
    expect(validarPasoBodega('ubicacion', FORM_BODEGA_INICIAL)).toBe(MENSAJE_UBICACION_INCOMPLETA)
    const sinDireccion = { ...FORM_COMPLETO, ubicacion: { ...FORM_COMPLETO.ubicacion, direccionExacta: '' } }
    expect(validarPasoBodega('ubicacion', sinDireccion)).toBe(MENSAJE_UBICACION_INCOMPLETA)
  })

  it('en el paso teléfono usa la validación de PhoneField', () => {
    expect(validarPasoBodega('telefono', FORM_BODEGA_INICIAL)).toBe(TELEFONO_OBLIGATORIO)
    expect(validarPasoBodega('telefono', FORM_COMPLETO)).toBeNull()
  })

  it('deja avanzar con los datos completos y el encargado es opcional', () => {
    expect(validarPasoBodega('ubicacion', FORM_COMPLETO)).toBeNull()
    expect(validarPasoBodega('encargado', FORM_COMPLETO)).toBeNull()
  })
})

describe('alta en una pantalla: valores sugeridos y errores por campo', () => {
  it('sugiere «Bodega principal» y normaliza el teléfono del negocio', () => {
    const form = formBodegaInicial('8888-8888')
    expect(form.nombre).toBe(NOMBRE_BODEGA_SUGERIDO)
    expect(form.nombre).toBe('Bodega principal')
    expect(form.telefono).toBe('+50688888888')
    expect(formBodegaInicial('+506 8888-8888').telefono).toBe('+50688888888')
    expect(formBodegaInicial('').telefono).toBe('')
    expect(formBodegaInicial(undefined, 'Main warehouse').nombre).toBe('Main warehouse')
  })

  it('telefonoSugeridoBodega acepta formatos locales e internacionales y descarta lo inválido', () => {
    expect(telefonoSugeridoBodega('8888-8888')).toBe('+50688888888')
    expect(telefonoSugeridoBodega('50688888888')).toBe('+50688888888')
    expect(telefonoSugeridoBodega('+1 202 555 0123')).toBe('+12025550123')
    expect(telefonoSugeridoBodega('123')).toBe('')
    expect(telefonoSugeridoBodega('no es un teléfono')).toBe('')
    expect(telefonoSugeridoBodega(null)).toBe('')
  })

  it('marca cada campo con su error y no deja guardar con datos incompletos', () => {
    const errores = erroresFormularioBodega(FORM_BODEGA_INICIAL)
    expect(errores.nombre).toBe(MENSAJE_NOMBRE_OBLIGATORIO)
    expect(errores.telefono).toBe(TELEFONO_OBLIGATORIO)
    expect(errores.ubicacion).toMatchObject({
      provincia: 'Elegí la provincia.',
      canton: 'Elegí el cantón.',
      direccionExacta: 'Escribí la dirección exacta.',
    })
    expect(formularioBodegaValido(FORM_BODEGA_INICIAL)).toBe(false)
    expect(formularioBodegaValido(FORM_COMPLETO)).toBe(true)
  })

  it('incluye el error de la tarifa de envío propio en la sección plegable', () => {
    const conEnvio: FormBodega = {
      ...FORM_COMPLETO,
      envioPropio: { activo: true, tarifa: '10.5' },
    }
    expect(erroresFormularioBodega(conEnvio).envioPropio).toContain('monto entero')
    expect(formularioBodegaValido(conEnvio)).toBe(false)
  })
})

describe('payloadCrearBodega', () => {
  it('arma el cuerpo de POST /api/bodegas con la ubicación de despacho y el teléfono normalizado', () => {
    expect(payloadCrearBodega(FORM_COMPLETO)).toEqual({
      nombreBodega: 'Bodega Central',
      telefono: '+50600000000',
      provincia: 'San José',
      canton: 'Escazú',
      direccionExacta: 'Frente al parque',
      permiteRetiroCliente: 'false',
    })
  })

  it('incluye el encargado solo si viene', () => {
    expect(payloadCrearBodega({ ...FORM_COMPLETO, encargado: ' Sofía ' }).encargadoNombre).toBe('Sofía')
  })
})

describe('crearBodegaVendedor', () => {
  beforeEach(() => create.mockReset())

  it('manda el teléfono y la ubicación que exige POST /api/bodegas', async () => {
    create.mockResolvedValue({ data: { success: true } })
    await crearBodegaVendedor(FORM_COMPLETO)
    expect(create).toHaveBeenCalledWith({
      nombreBodega: 'Bodega Central',
      telefono: '+50600000000',
      provincia: 'San José',
      canton: 'Escazú',
      direccionExacta: 'Frente al parque',
      permiteRetiroCliente: 'false',
    })
  })

  it('incluye el encargado solo si viene', async () => {
    create.mockResolvedValue({ data: { success: true } })
    await crearBodegaVendedor({ ...FORM_COMPLETO, nombre: 'B', encargado: ' Sofía ' })
    expect(create).toHaveBeenCalledWith(expect.objectContaining({ encargadoNombre: 'Sofía' }))
  })
})

describe('mensajeErrorGuardarBodega', () => {
  it('403 por límite de plan: muestra el motivo del backend', () => {
    const err = errorHttp(403, {
      error: 'LIMIT_REACHED',
      message: 'Has alcanzado el límite de bodegas de tu plan (1/1).',
      upgrade: 'Plan actual: «Emprendedor».',
    })
    expect(mensajeErrorGuardarBodega(err)).toBe('Has alcanzado el límite de bodegas de tu plan (1/1).')
  })

  it('403 por límite sin mensaje: texto propio', () => {
    expect(mensajeErrorGuardarBodega(errorHttp(403, { error: 'LIMIT_REACHED' }))).toBe(ERROR_LIMITE_BODEGAS)
  })

  it('400 de validación conocida: muestra el campo que falta', () => {
    const err = errorHttp(400, { success: false, message: 'El teléfono es obligatorio' })
    expect(mensajeErrorGuardarBodega(err)).toBe('El teléfono es obligatorio.')
    expect(mensajeErrorGuardarBodega(errorHttp(400, { message: 'La dirección es obligatoria' })))
      .toBe('La dirección es obligatoria.')
    expect(mensajeErrorGuardarBodega(errorHttp(400, { message: TELEFONO_INVALIDO })))
      .toBe(`${TELEFONO_INVALIDO}.`)
  })

  it('400 con texto interno (excepción cruda): no lo muestra', () => {
    const err = errorHttp(400, { message: 'could not execute statement; SQL [n/a]; constraint [null]' })
    expect(mensajeErrorGuardarBodega(err)).toBe(ERROR_DATOS_BODEGA)
  })

  it('otro 403, 5xx o error de red: genérico', () => {
    expect(mensajeErrorGuardarBodega(errorHttp(403, { message: 'Acceso denegado' }))).toBe(ERROR_GUARDAR_BODEGA)
    expect(mensajeErrorGuardarBodega(errorHttp(500, { message: 'NullPointerException' }))).toBe(ERROR_GUARDAR_BODEGA)
    expect(mensajeErrorGuardarBodega(new Error('Network Error'))).toBe(ERROR_GUARDAR_BODEGA)
    expect(mensajeErrorGuardarBodega(null)).toBe(ERROR_GUARDAR_BODEGA)
  })
})
