import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { ContenidoVista } from '@/services/contenidoService'
import { aceptarReglas, CLAVE_REGLAS_FOTOS, reglasAceptadas } from './reglasFotos'
import { baseDeContenido } from './useBaseContenido'
import { aCuerpo, aFormulario, FORMULARIO_VACIO, hayErrores, validarContenido, type FormularioContenido } from './contenidoValidacion'

const valido: FormularioContenido = {
  ...FORMULARIO_VACIO,
  tipo: 'DETRAS',
  titulo: 'Así hacemos el pan',
  intro: 'Todos los días de madrugada.',
  imagenes: ['/a.jpg'],
}

describe('validarContenido', () => {
  it('un formulario completo no tiene errores al publicar', () => {
    expect(hayErrores(validarContenido(valido, true))).toBe(false)
  })

  it('un borrador solo exige tipo y título', () => {
    expect(validarContenido({ ...FORMULARIO_VACIO, tipo: 'CONSEJO', titulo: 'Hola' }, false)).toEqual({})
    expect(validarContenido(FORMULARIO_VACIO, false)).toEqual({ tipo: 'tipoRequerido', titulo: 'tituloRequerido' })
  })

  it('publicar exige intro y al menos una foto o un video', () => {
    const e = validarContenido({ ...valido, intro: '', imagenes: [] }, true)
    expect(e.intro).toBe('introRequerida')
    expect(e.medios).toBe('faltanMedios')
    expect(hayErrores(validarContenido({ ...valido, imagenes: [], videoClave: 'k' }, true))).toBe(false)
    expect(hayErrores(validarContenido({ ...valido, imagenes: [], videoUrl: 'https://youtu.be/abc' }, true))).toBe(false)
  })

  it('respeta los límites de 80, 600, 8 pasos de 140, 5 fotos y 3 productos', () => {
    expect(validarContenido({ ...valido, titulo: 'x'.repeat(81) }, false).titulo).toBe('tituloLargo')
    expect(validarContenido({ ...valido, titulo: 'x'.repeat(80) }, false).titulo).toBeUndefined()
    expect(validarContenido({ ...valido, intro: 'x'.repeat(601) }, false).intro).toBe('introLarga')
    expect(validarContenido({ ...valido, pasos: Array(9).fill('a') }, false).pasos).toBe('muchosPasos')
    expect(validarContenido({ ...valido, pasos: ['x'.repeat(141)] }, false).pasos).toBe('pasoLargo')
    expect(validarContenido({ ...valido, imagenes: Array(6).fill('/a.jpg') }, false).imagenes).toBe('muchasFotos')
    expect(validarContenido({ ...valido, productoIds: [1, 2, 3, 4] }, false).productos).toBe('muchosProductos')
  })

  it('videoUrl y videoClave son excluyentes, y el enlace debe ser de YouTube, Instagram o TikTok', () => {
    expect(validarContenido({ ...valido, videoUrl: 'https://youtu.be/a', videoClave: 'k' }, false).videoDoble).toBe('videoDoble')
    expect(validarContenido({ ...valido, videoUrl: 'https://ejemplo.com/v' }, false).video).toBe('enlaceNoPermitido')
    expect(validarContenido({ ...valido, videoUrl: 'http://youtu.be/a' }, false).video).toBe('enlaceNoPermitido')
  })
})

describe('aCuerpo y aFormulario', () => {
  it('limpia pasos vacíos y manda null en lo que no se usa', () => {
    const c = aCuerpo({ ...valido, titulo: '  Pan  ', pasos: ['Uno', '  ', 'Dos '], videoUrl: '  ' })
    expect(c).toMatchObject({ titulo: 'Pan', pasos: ['Uno', 'Dos'], videoUrl: null, videoClave: null, productoIds: [] })
  })

  it('aFormulario lee un ContenidoVista del servidor', () => {
    const vista = {
      tipo: 'USO', titulo: 'T', intro: 'I', pasos: ['a'], imagenes: ['/x'], videoUrl: null, videoClave: 'k', productoIds: [5],
    } as unknown as ContenidoVista
    expect(aFormulario(vista)).toEqual({
      tipo: 'USO', titulo: 'T', intro: 'I', pasos: ['a'], imagenes: ['/x'], videoUrl: '', videoClave: 'k', productoIds: [5],
    })
  })
})

describe('reglas de fotos y rutas', () => {
  const guardado = new Map<string, string>()
  beforeEach(() => {
    guardado.clear()
    vi.stubGlobal('localStorage', {
      getItem: (k: string) => guardado.get(k) ?? null,
      setItem: (k: string, v: string) => { guardado.set(k, v) },
    })
  })
  afterEach(() => vi.unstubAllGlobals())

  it('la primera vez no están aceptadas; «Entendí» se guarda en localStorage', () => {
    expect(reglasAceptadas()).toBe(false)
    aceptarReglas()
    expect(reglasAceptadas()).toBe(true)
    expect(guardado.get(CLAVE_REGLAS_FOTOS)).toBe('1')
  })

  it('baseDeContenido saca el prefijo del panel', () => {
    expect(baseDeContenido('/emprendedor/contenido/nuevo')).toBe('/emprendedor')
    expect(baseDeContenido('/pyme/contenido/3/editar')).toBe('/pyme')
    expect(baseDeContenido('/otra')).toBe('')
  })
})
