import { describe, expect, it } from 'vitest'
import { cumpleContraste, razonContraste } from '@/utils/contraste'
import es from '@/i18n/locales/es.json'
import en from '@/i18n/locales/en.json'
import pt from '@/i18n/locales/pt.json'
import { PATRONES, urlPatron } from './patrones'
import { TEMAS_PERFIL, temaPorId, type Paleta } from './temas'
import { coloresDerivados, mezclar, opacidadVelo, variablesTema } from './variablesTema'

const PALETAS: Array<[string, Paleta]> = TEMAS_PERFIL.flatMap((t) => [
  [`${t.id} claro`, t.claro] as [string, Paleta],
  [`${t.id} oscuro`, t.oscuro] as [string, Paleta],
])

describe('catálogo de temas', () => {
  it('hay al menos 24, con id único y corto', () => {
    expect(TEMAS_PERFIL.length).toBeGreaterThanOrEqual(24)
    expect(new Set(TEMAS_PERFIL.map((t) => t.id)).size).toBe(TEMAS_PERFIL.length)
    for (const t of TEMAS_PERFIL) expect(t.id).toMatch(/^[a-z]{3,20}$/)
  })

  it('no son variaciones de color: la composición (encabezado + tarjeta + rejilla) y la textura no se repiten', () => {
    expect(new Set(TEMAS_PERFIL.map((t) => `${t.portada}|${t.tarjeta}|${t.rejilla}`)).size).toBe(TEMAS_PERFIL.length)
    expect(new Set(TEMAS_PERFIL.map((t) => t.patron)).size).toBe(TEMAS_PERFIL.length)
  })

  it('cada tema tiene nombre y descripción propios en es, en y pt', () => {
    const ids = TEMAS_PERFIL.map((t) => t.id).sort()
    for (const idioma of [es, en, pt]) {
      const textos = idioma.aparienciaTienda.temas as Record<string, { nombre: string; para: string }>
      expect(Object.keys(textos).sort()).toEqual(ids)
      expect(new Set(Object.values(textos).map((x) => x.nombre)).size).toBe(ids.length)
    }
  })

  it('un id desconocido es «sin tema»', () => {
    expect(temaPorId('cafeteria')?.id).toBe('cafeteria')
    for (const v of ['no-existe', '', null, undefined, 3, {}]) expect(temaPorId(v)).toBeNull()
  })
})

describe.each(PALETAS)('contraste AA: %s', (_nombre, p) => {
  const d = coloresDerivados(p)

  it('texto sobre página (también sobre el trazo de la textura) y tarjetas', () => {
    for (const texto of [p.texto, p.sub]) expect(cumpleContraste(texto, [p.bg, p.sup, d.tramaPagina])).toBe(true)
  })

  it('texto del encabezado y del acento', () => {
    expect(cumpleContraste(d.portadaTexto, [p.portada, d.tramaPortada])).toBe(true)
    expect(cumpleContraste(d.acentoTexto, [p.acento])).toBe(true)
  })

  it('la foto de fondo nunca tapa el texto, sea cual sea la foto', () => {
    const velo = opacidadVelo(p.bg, p.texto)
    expect(velo).toBeLessThan(1)
    for (const pixel of ['#000000', '#FFFFFF', '#FF0000', '#00FF00', '#0000FF', '#808080']) {
      expect(razonContraste(p.texto, mezclar(pixel, p.bg, velo))).toBeGreaterThanOrEqual(4.5)
    }
  })
})

describe('variables y texturas', () => {
  it('cada tema trae modo claro y oscuro, sin valores vacíos', () => {
    for (const t of TEMAS_PERFIL) {
      const v = variablesTema(t) as Record<string, string>
      expect(v['--tt-c-bg']).toBe(t.claro.bg)
      expect(v['--tt-o-bg']).toBe(t.oscuro.bg)
      for (const valor of Object.values(v)) expect(valor).toMatch(/\S/)
      for (const c of [...Object.values(t.claro), ...Object.values(t.oscuro)]) expect(c).toMatch(/^#[0-9A-F]{6}$/)
    }
  })

  it('las texturas son data: con todo codificado', () => {
    for (const clave of Object.keys(PATRONES) as Array<keyof typeof PATRONES>) {
      expect(urlPatron(clave, '#112233')).toMatch(/^url\("data:image\/svg\+xml,[^"<>\s]+"\)$/)
    }
  })
})
