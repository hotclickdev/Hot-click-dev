import { describe, expect, it } from 'vitest'
import {
  CLAVES_ESTILO_TIENDA, ESTILO_TIENDA_POR_DEFECTO, TEMAS_TIENDA, estiloDesdeCategoria, estiloPerfilTienda, resolverEstiloTienda,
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
