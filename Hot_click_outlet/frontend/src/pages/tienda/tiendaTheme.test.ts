import { describe, expect, it } from 'vitest'
import { cumpleContraste } from '@/utils/contraste'
import {
  CLAVES_ESTILO_TIENDA, ESTILO_TIENDA_POR_DEFECTO, acentoPropio, TEMAS_TIENDA, estiloDesdeCategoria, estiloMarcaTienda, estiloPerfilTienda, resolverEstiloTienda,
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
