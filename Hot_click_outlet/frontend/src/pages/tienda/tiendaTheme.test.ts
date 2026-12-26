import { describe, expect, it } from 'vitest'
import { cumpleContraste } from '@/utils/contraste'
import {
  CLAVES_ESTILO_TIENDA, ESTILO_TIENDA_POR_DEFECTO, acentoPropio, coloresPersonalizados, marcaTienda, TEMAS_TIENDA, estiloDesdeCategoria, estiloMarcaTienda, estiloPerfilTienda, resolverEstiloTienda,
} from './tiendaTheme'

describe('resolverEstiloTienda: estilo elegido, categoría y por defecto', () => {
  it('el estilo elegido por el negocio manda sobre la categoría', () => {
    expect(resolverEstiloTienda('panaderia', 'Tecnología')).toBe('panaderia')
    expect(resolverEstiloTienda(' Café ', 'Ropa')).toBe('cafe')
  })

  it('con estilo vacío usa la categoría del negocio', () => {
    expect(resolverEstiloTienda('', 'Tecnología')).toBe('tecnologia')
    expect(resolverEstiloTienda(null, 'Ropa')).toBe('moda')
    expect(resolverEstiloTienda(undefined, 'Hogar')).toBe('casa')
    expect(resolverEstiloTienda('', 'Panadería y repostería')).toBe('panaderia')
  })

  it('un estilo que no está en la lista se ignora y cae a la categoría', () => {
    expect(resolverEstiloTienda('neon', 'Ropa')).toBe('moda')
  })

  it('sin estilo ni categoría conocida queda el estilo por defecto', () => {
    expect(resolverEstiloTienda('', '')).toBe(ESTILO_TIENDA_POR_DEFECTO)
    expect(resolverEstiloTienda(null, 'Servicios legales')).toBe(ESTILO_TIENDA_POR_DEFECTO)
  })
})

describe('temas de tienda', () => {
  it('hay exactamente 8 estilos y cada uno tiene su tema', () => {
    expect(CLAVES_ESTILO_TIENDA).toHaveLength(8)
    for (const clave of CLAVES_ESTILO_TIENDA) expect(TEMAS_TIENDA[clave].clave).toBe(clave)
  })

  it('la categoría sin palabras conocidas no devuelve estilo', () => {
    expect(estiloDesdeCategoria('Servicios legales')).toBeNull()
    expect(estiloDesdeCategoria('')).toBeNull()
  })

  it('las variables del perfil solo tocan las de la tienda, no los botones de HotClick', () => {
    const vars = Object.keys(estiloPerfilTienda(TEMAS_TIENDA.cafe))
    expect(vars).not.toContain('--hc-primary-boton')
    expect(vars).not.toContain('--hc-red-500')
    expect(vars).toContain('--t-surface')
  })
})

describe('N-050: contraste de los temas de tienda', () => {
  const vars = (estilo: object) => estilo as Record<string, string>

  it.each(CLAVES_ESTILO_TIENDA)('%s: textos y texto sobre el acento a 4,5:1; borde del «+» a 3:1', (clave) => {
    const tema = TEMAS_TIENDA[clave]
    const v = vars(estiloPerfilTienda(tema))
    expect(cumpleContraste(v['--t-accent-texto'], [v['--t-accent']])).toBe(true)
    expect(cumpleContraste(tema.fg, [tema.bg, tema.card])).toBe(true)
    expect(cumpleContraste(tema.sub, [tema.bg, tema.card])).toBe(true)
    expect(cumpleContraste(tema.acento, [tema.card], 3)).toBe(true)
  })

  it('cualquier color de marca trae un texto legible', () => {
    for (const color of ['#7FD1FF', '#FFE08A', '#3D8BFF', '#E73B33', '#808080', '#000000', '#FFFFFF']) {
      const v = vars(estiloMarcaTienda({ colorPrimario: color, colorSecundario: color, colorAcento: color }))
      for (const t of ['--t-primary', '--t-secondary', '--t-accent']) {
        expect(cumpleContraste(v[`${t}-texto`], [v[t]]), `${t} ${color}`).toBe(true)
      }
    }
  })

  it('el Rojo Hot por defecto conserva el texto blanco: usa el rojo de botón de la marca', () => {
    expect(vars(estiloMarcaTienda(null))).toMatchObject({ '--t-primary': '#D02A23', '--t-primary-texto': '#FFFFFF' })
    expect(vars(estiloMarcaTienda({ colorPrimario: '#e73b33' }))['--t-primary']).toBe('#D02A23')
  })
})

describe('acento de marca sobre el estilo de la tienda', () => {
  const tema = TEMAS_TIENDA.cafe
  const vars = (s: object) => s as Record<string, string>

  it('un acento inválido o vacío deja el acento del estilo; uno válido (también el predeterminado) siempre gana', () => {
    for (const c of [{ colorAcento: 'azul' }, { colorAcento: '#abc' }, { colorAcento: '' }, {}, null]) {
      expect(acentoPropio(c)).toBeNull()
    }
    expect(acentoPropio({ colorAcento: '#1747A8' })).toBe('#1747A8')
    expect(vars(estiloPerfilTienda(tema, null))['--t-accent']).toBe(tema.acento)
    expect(estiloPerfilTienda(tema)).toEqual(estiloPerfilTienda(tema, null))
  })

  it('un acento propio pisa el del estilo y su texto se lee', () => {
    expect(acentoPropio({ colorAcento: '#2B6C8F' })).toBe('#2B6C8F')
    const v = vars(estiloPerfilTienda(tema, '#7FD1FF'))
    expect(v['--t-accent']).toBe('#7FD1FF')
    expect(cumpleContraste(v['--t-accent-texto'], ['#7FD1FF'])).toBe(true)
  })
})

describe('coloresPersonalizados y marcaTienda', () => {
  const PROPIOS = { colorPrimario: '#2F6B4F', colorSecundario: '#1D3B2C', colorAcento: '#3F7D5E' }

  it('nulos, vacíos, inválidos o iguales a los predeterminados (sin importar mayúsculas) no cuentan', () => {
    for (const e of [null, {}, { colorPrimario: null }, { colorPrimario: '#e73b33', colorSecundario: '#152b5e', colorAcento: '#1747a8' }, { colorAcento: 'azul' }, { colorPrimario: '' }]) {
      expect(coloresPersonalizados(e)).toEqual({ primario: false, secundario: false, acento: false, alguno: false })
    }
  })

  it('cada color propio se reconoce por separado', () => {
    expect(coloresPersonalizados(PROPIOS)).toEqual({ primario: true, secundario: true, acento: true, alguno: true })
    expect(coloresPersonalizados({ colorSecundario: '#1D3B2C' })).toEqual({ primario: false, secundario: true, acento: false, alguno: true })
  })

  it('apagado, o sin colores propios, la marca no cambia nada', () => {
    const nada = { bannerPrincipal: false, suave: false, acento: null }
    expect(marcaTienda(PROPIOS, false)).toEqual(nada)
    expect(marcaTienda(null, true)).toEqual(nada)
    expect(marcaTienda({ colorPrimario: '#E73B33', colorSecundario: '#152B5E', colorAcento: '#1747A8' }, true)).toEqual(nada)
  })

  it('encendido y personalizado: principal en el banner, secundario suave, acento propio; lo no personalizado queda como siempre', () => {
    expect(marcaTienda(PROPIOS, true)).toEqual({ bannerPrincipal: true, suave: true, acento: '#3F7D5E' })
    expect(marcaTienda({ colorAcento: '#3F7D5E' }, true)).toEqual({ bannerPrincipal: false, suave: false, acento: '#3F7D5E' })
  })
})
