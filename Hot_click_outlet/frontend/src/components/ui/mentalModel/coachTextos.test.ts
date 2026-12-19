import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { describe, expect, it } from 'vitest'
import { claveTextoBienvenida, claveTituloBienvenida, textoBotonPaso, type VarianteBienvenida } from './coachTextos'

/** QA roles de negocio: la bienvenida y las guías del panel salían en español con el idioma en en/pt. */
const leer = (lng: string) =>
  JSON.parse(readFileSync(resolve(__dirname, `../../../i18n/locales/${lng}.json`), 'utf8')) as Record<string, unknown>

function valor(obj: Record<string, unknown>, clave: string): unknown {
  return clave.split('.').reduce<unknown>((acc, k) => (acc as Record<string, unknown> | undefined)?.[k], obj)
}

const IDIOMAS = ['es', 'en', 'pt'].map((lng) => [lng, leer(lng)] as const)
const VARIANTES: VarianteBienvenida[] = ['seller', 'visitante', 'admin']

describe('textos del coach de guías', () => {
  const claves = [
    ...VARIANTES.flatMap((v) => [claveTituloBienvenida(v).clave, claveTituloBienvenida(v, 'Ana').clave, claveTextoBienvenida(v)]),
    ...['sub', 'empezar', 'elegirModo', 'omitir', 'modosTitulo', 'modosSub', 'volver'].map((k) => `admin.vendedor.guias.bienvenida.${k}`),
    ...['omitir', 'listo', 'entendido', 'siguiente'].map((k) => `admin.vendedor.guias.paso.${k}`),
    'admin.vendedor.guias.volverAVer',
    ...['perfil', 'notificaciones', 'cobro', 'telegram', 'ayuda', 'consultas', 'bodegas', 'recoleccion', 'negocio', 'plan', 'equipo', 'sucursales', 'cerrarSesion']
      .map((k) => `admin.vendedor.opciones.filas.${k}`),
  ]

  it.each(IDIOMAS)('todas las claves existen en %s', (_lng, datos) => {
    for (const c of claves) expect(typeof valor(datos, c), c).toBe('string')
  })

  it('en/pt no repiten el texto en español', () => {
    const es = IDIOMAS[0][1]
    for (const [, datos] of IDIOMAS.slice(1)) {
      expect(valor(datos, 'admin.vendedor.guias.bienvenida.omitir')).not.toBe(valor(es, 'admin.vendedor.guias.bienvenida.omitir'))
      expect(valor(datos, 'admin.vendedor.opciones.filas.cerrarSesion')).not.toBe(valor(es, 'admin.vendedor.opciones.filas.cerrarSesion'))
    }
  })

  it('el título con nombre lleva el nombre al final (antes: «Bienvenido, Ana a tu negocio»)', () => {
    expect(claveTituloBienvenida('seller', 'Ana')).toEqual({ clave: 'admin.vendedor.guias.bienvenida.sellerNombre', valores: { nombre: 'Ana' } })
    for (const [, datos] of IDIOMAS) expect(String(valor(datos, 'admin.vendedor.guias.bienvenida.sellerNombre'))).toMatch(/, \{\{nombre\}\}$/)
    expect(claveTituloBienvenida('admin')).toEqual({ clave: 'admin.vendedor.guias.bienvenida.admin' })
  })

  it('botón del paso', () => {
    expect(textoBotonPaso(false, true)).toBe('siguiente')
    expect(textoBotonPaso(true, true)).toBe('listo')
    expect(textoBotonPaso(true, false)).toBe('entendido')
  })
})
