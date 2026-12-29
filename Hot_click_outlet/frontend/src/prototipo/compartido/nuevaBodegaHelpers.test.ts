import { beforeEach, describe, expect, it, vi } from 'vitest'
import es from '@/i18n/locales/es.json'
import en from '@/i18n/locales/en.json'
import pt from '@/i18n/locales/pt.json'
import { crearBodegaVendedor } from './bodegasVendedorApi'
import {
  ERROR_DATOS_BODEGA,
  ERROR_GUARDAR_BODEGA,
  ERROR_LIMITE_BODEGAS,
  FORM_BODEGA_INICIAL,
  TELEFONO_INVALIDO,
  TELEFONO_OBLIGATORIO,
  avisoTopeBodegas,
  camposFaltantesAltaBodega,
  nombreBodegaRepetido,
  claveErrorGuardarBodega,
  conSugerencias,
  soloCompletaDivision, erroresAltaBodega,
  mensajeErrorGuardarBodega,
  normalizarTelefonoBodega,
  payloadCrearBodega,
  telefonoSugeridoBodega,
  validarTelefonoBodega,
  type FormBodega,
} from './nuevaBodegaHelpers'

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

describe('erroresAltaBodega', () => {
  it('formulario vacío: marca todos los campos obligatorios a la vez', () => {
    expect(erroresAltaBodega(FORM_BODEGA_INICIAL)).toEqual({
      nombre: 'nombreObligatorio',
      telefono: 'telefonoObligatorio',
      provincia: 'provinciaObligatoria',
      canton: 'cantonObligatorio',
      direccionExacta: 'direccionObligatoria',
    })
  })

  it('completo: sin errores; distrito, pin y encargado son opcionales', () => {
    expect(erroresAltaBodega(FORM_COMPLETO)).toEqual({})
  })

  it('distingue teléfono inválido, dirección larga y tarifa inválida', () => {
    expect(erroresAltaBodega({
      ...FORM_COMPLETO,
      telefono: '+5060000',
      ubicacion: { ...FORM_COMPLETO.ubicacion, direccionExacta: 'd'.repeat(256) },
      envioPropio: { activo: true, tarifa: '10,5' },
    })).toEqual({ telefono: 'telefonoInvalido', direccionExacta: 'direccionLarga', envioPropio: 'tarifaInvalida' })
  })

  it('cada clave de error tiene texto en es, en y pt', () => {
    const claves = [
      'nombreObligatorio', 'telefonoObligatorio', 'telefonoInvalido', 'provinciaObligatoria', 'cantonObligatorio',
      'direccionObligatoria', 'direccionLarga', 'errorGuardar', 'errorLimite', 'errorDatos', 'direccionBuscando',
      'direccionLista', 'direccionParcial', 'direccionError', 'direccionLimite', 'direccionSinResultados',
    ]
    for (const idioma of [es, en, pt]) {
      const textos = idioma.admin.vendedor.bodega as Record<string, string>
      expect(claves.filter((clave) => !textos[clave])).toEqual([])
    }
  })
})

describe('camposFaltantesAltaBodega', () => {
  it('nombra solo la dirección exacta cuando el resto está completo', () => {
    const sinDireccion = { ...FORM_COMPLETO, ubicacion: { ...FORM_COMPLETO.ubicacion, direccionExacta: '' } }
    expect(camposFaltantesAltaBodega(sinDireccion)).toEqual(['direccionExacta'])
  })

  it('enumera en orden de pantalla lo que falta, incluida la tarifa de envío propio', () => {
    expect(camposFaltantesAltaBodega(FORM_BODEGA_INICIAL)).toEqual([
      'nombre', 'telefono', 'provincia', 'canton', 'direccionExacta',
    ])
    const conEnvio = { ...FORM_COMPLETO, envioPropio: { activo: true, tarifa: '10,5' } }
    expect(camposFaltantesAltaBodega(conEnvio)).toEqual(['envioPropio'])
  })
})

describe('sugerencias del alta', () => {
  it('telefonoSugeridoBodega: agrega el +506 al número local y descarta lo inválido', () => {
    expect(telefonoSugeridoBodega('0000-0002')).toBe('+50600000002')
    expect(telefonoSugeridoBodega('+506 0000 0002')).toBe('+50600000002')
    expect(telefonoSugeridoBodega('123')).toBe('')
    expect(telefonoSugeridoBodega(null)).toBe('')
  })

  it('primera bodega: completa nombre y teléfono, aunque PhoneField ya haya puesto el prefijo', () => {
    const form = conSugerencias({ ...FORM_BODEGA_INICIAL, telefono: '+506' }, { telefono: '+50600000002', esPrimera: true }, 'Bodega principal')
    expect(form).toMatchObject({ nombre: 'Bodega principal', telefono: '+50600000002' })
  })

  it('no pisa lo que el usuario ya escribió', () => {
    const escrito = { ...FORM_BODEGA_INICIAL, nombre: 'Mi bodega', telefono: '+5060000' }
    expect(conSugerencias(escrito, { telefono: '+50600000002', esPrimera: true }, 'Bodega principal')).toEqual(escrito)
  })

  it('con otra bodega no repite el nombre sugerido', () => {
    expect(conSugerencias(FORM_BODEGA_INICIAL, { telefono: '', esPrimera: false }, 'Bodega principal').nombre).toBe('')
  })
})

describe('tope de bodegas del plan', () => {
  const plan = { loaded: true, loadError: false, planNombre: 'EMPRENDEDOR', maxBodegas: 1 }

  it('avisa al llegar al tope o pasarlo', () => {
    expect(avisoTopeBodegas(plan, 1)).toContain('1 bodega.')
    expect(avisoTopeBodegas({ ...plan, maxBodegas: 2 }, 3)).toContain('2 bodegas.')
  })

  it('no bloquea con cupo, sin tope o sin dato seguro del plan', () => {
    expect(avisoTopeBodegas(plan, 0)).toBeNull()
    expect(avisoTopeBodegas({ ...plan, maxBodegas: -1 }, 9)).toBeNull()
    expect(avisoTopeBodegas({ ...plan, loaded: false }, 1)).toBeNull()
    expect(avisoTopeBodegas({ ...plan, loadError: true }, 1)).toBeNull()
    expect(avisoTopeBodegas({ ...plan, planNombre: 'Sin plan' }, 1)).toBeNull()
  })
})

describe('nombreBodegaRepetido', () => {
  it('ignora mayúsculas, tildes y espacios de más', () => {
    expect(nombreBodegaRepetido('  bodega   san jose ', ['Bodega San José'])).toBe(true)
  })

  it('no avisa con un nombre distinto o vacío', () => {
    expect(nombreBodegaRepetido('Bodega Norte', ['Bodega Sur'])).toBe(false)
    expect(nombreBodegaRepetido('  ', [''])).toBe(false)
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
  it('los textos propios tienen clave de idioma; los del servidor no', () => {
    expect(claveErrorGuardarBodega(ERROR_GUARDAR_BODEGA)).toBe('errorGuardar')
    expect(claveErrorGuardarBodega(ERROR_LIMITE_BODEGAS)).toBe('errorLimite')
    expect(claveErrorGuardarBodega(ERROR_DATOS_BODEGA)).toBe('errorDatos')
    expect(claveErrorGuardarBodega('Has alcanzado el límite de bodegas de tu plan (1/1).')).toBeUndefined()
  })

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

describe('soloCompletaDivision', () => {
  const base = { provincia: 'San José', canton: 'Escazú', distrito: '' }

  it('es true al llenar un nivel vacío', () => {
    expect(soloCompletaDivision(base, { ...base, distrito: 'San Rafael' })).toBe(true)
  })

  it('es false al reemplazar un nivel ya puesto', () => {
    expect(soloCompletaDivision(base, { ...base, canton: 'Belén' })).toBe(false)
    expect(soloCompletaDivision(base, { provincia: 'Heredia', canton: '', distrito: '' })).toBe(false)
  })
})
