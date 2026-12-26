import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { describe, expect, it } from 'vitest'
import es from '@/i18n/locales/es.json'
import en from '@/i18n/locales/en.json'
import pt from '@/i18n/locales/pt.json'
import { APARIENCIA_VACIA, type AparienciaTienda } from '@/services/aparienciaTienda'
import {
  PLANTILLAS, TIPOS_PLANTILLA, aplicarPlantilla, plantillaActiva, plantillaAplicada, plantillasRecomendadas, tipoDeCategoria,
} from './plantillas'
import { TEMAS_PERFIL } from './temas'

const IDIOMAS = { es, en, pt }
const FONDO = '/api/img/negocio/1/fondo.jpg'

function idsDelBackend(): string[] {
  const java = readFileSync(resolve(__dirname, '../../../../src/main/java/com/hotclick/service/apariencia/TemaTienda.java'), 'utf8')
  const lista = /IDS = List\.of\(([^)]*)\)/.exec(java)?.[1] ?? ''
  return [...lista.matchAll(/"([a-z0-9-]+)"/g)].map((m) => m[1])
}

describe('catálogo de plantillas', () => {
  it('cada plantilla usa un tema que existe en el frontend y que el backend acepta', () => {
    const backend = idsDelBackend()
    expect(backend.length).toBeGreaterThan(20)
    const frontend = TEMAS_PERFIL.map((t) => t.id)
    for (const p of PLANTILLAS) {
      expect(frontend, p.id).toContain(p.temaId)
      expect(backend, p.id).toContain(p.temaId)
      expect(['cubrir', 'mosaico']).toContain(p.fondoModo)
    }
  })

  it('ids únicos y cada tipo tiene al menos una plantilla', () => {
    expect(new Set(PLANTILLAS.map((p) => p.id)).size).toBe(PLANTILLAS.length)
    for (const tipo of TIPOS_PLANTILLA) expect(PLANTILLAS.some((p) => p.tipo === tipo), tipo).toBe(true)
  })

  it('nombre, descripción y tipos en es, en y pt, sin textos vacíos', () => {
    for (const [idioma, json] of Object.entries(IDIOMAS)) {
      const a = json.aparienciaTienda.plantillas as { items: Record<string, { nombre: string; descripcion: string }>; tipos: Record<string, string>; modos: Record<string, string> }
      expect(Object.keys(a.items).sort(), idioma).toEqual(PLANTILLAS.map((p) => p.id).sort())
      expect(Object.keys(a.tipos).sort(), idioma).toEqual([...TIPOS_PLANTILLA].sort())
      expect(Object.keys(a.modos).sort(), idioma).toEqual(['cubrir', 'mosaico'])
      for (const v of [...Object.values(a.items).flatMap((x) => [x.nombre, x.descripcion]), ...Object.values(a.tipos)]) expect(v).toMatch(/\S/)
    }
  })

  it('las claves de la vista previa y de las plantillas tienen paridad entre idiomas', () => {
    const claves = (o: unknown, prefijo = ''): string[] =>
      o !== null && typeof o === 'object'
        ? Object.entries(o).flatMap(([k, v]) => claves(v, `${prefijo}${k}.`))
        : [prefijo]
    for (const parte of ['plantillas', 'vista'] as const) {
      const base = claves(es.aparienciaTienda[parte]).sort()
      expect(claves(en.aparienciaTienda[parte]).sort()).toEqual(base)
      expect(claves(pt.aparienciaTienda[parte]).sort()).toEqual(base)
    }
  })
})

describe('recomendadas por categoría', () => {
  it.each([
    ['Cafetería', 'comida'], ['Panadería', 'comida'], ['Ropa urbana', 'moda'], ['Joyería', 'moda'], ['Belleza', 'belleza'],
    ['Tecnología', 'tecnologia'], ['Floristería', 'hogar'], ['Mascotas', 'mascotas'], ['Deportes', 'deportes'], ['Regalos y fiestas', 'regalos'],
    ['Servicios profesionales', 'servicios'], ['Arte', 'minimalista'],
  ])('«%s» es del tipo %s', (categoria, tipo) => {
    expect(tipoDeCategoria(categoria)).toBe(tipo)
    expect(plantillasRecomendadas(categoria).every((p) => p.tipo === tipo)).toBe(true)
    expect(plantillasRecomendadas(categoria).length).toBeGreaterThan(0)
  })

  it('sin dato o sin coincidencia no hay recomendadas', () => {
    for (const v of [null, undefined, '', '   ', 'xyz']) {
      expect(tipoDeCategoria(v)).toBeNull()
      expect(plantillasRecomendadas(v)).toEqual([])
    }
  })
})

describe('aplicar una plantilla (solo rellena el borrador)', () => {
  const cafe = PLANTILLAS.find((p) => p.id === 'panaderia')!

  it('cambia el tema y deja el fondo y su modo como están si no hay imagen', () => {
    const r = aplicarPlantilla(APARIENCIA_VACIA, cafe)
    expect(r).toEqual({ ...APARIENCIA_VACIA, temaId: 'panaderia' })
    expect(r.fondoModo).toBe('cubrir')
  })

  it('con imagen de fondo aplica el modo recomendado sin tocar la imagen', () => {
    const antes: AparienciaTienda = { temaId: 'calma', fondoUrl: FONDO, fondoModo: 'cubrir' }
    expect(aplicarPlantilla(antes, cafe)).toEqual({ temaId: 'panaderia', fondoUrl: FONDO, fondoModo: 'mosaico' })
    expect(antes.temaId).toBe('calma')
  })

  it('plantillaActiva: gana la última tocada si sigue vigente; si no, la primera que coincide', () => {
    const servicios = PLANTILLAS.find((p) => p.id === 'servicios')!
    const ferreteria = PLANTILLAS.find((p) => p.id === 'ferreteria')!
    expect(servicios.temaId).toBe(ferreteria.temaId)
    const borrador = aplicarPlantilla(APARIENCIA_VACIA, servicios)
    expect(plantillaActiva(borrador, 'servicios')).toBe('servicios')
    expect(plantillaActiva(borrador, null)).toBe(PLANTILLAS.find((p) => p.temaId === 'taller')!.id)
    expect(plantillaActiva(APARIENCIA_VACIA, 'servicios')).toBeNull()
    expect(plantillaAplicada({ ...borrador, fondoUrl: FONDO, fondoModo: 'mosaico' }, servicios)).toBe(false)
  })
})
