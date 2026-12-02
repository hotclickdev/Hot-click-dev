import { describe, expect, it } from 'vitest'
import { enlacesFooter, mostrarBlogEnMenu } from './blogEnMenu'

describe('blog en el menú según artículos publicados', () => {
  it('sin artículos el blog no se muestra; con 1 o más, sí', () => {
    expect(mostrarBlogEnMenu(0)).toBe(false)
    expect(mostrarBlogEnMenu(1)).toBe(true)
    expect(mostrarBlogEnMenu(7)).toBe(true)
  })

  it('el pie no lleva el blog mientras esté vacío', () => {
    expect(enlacesFooter(0).map((e) => e.to)).not.toContain('/blog')
  })

  it('con artículos el pie lleva el blog después de Contacto, sin perder los demás', () => {
    const claves = enlacesFooter(2).map((e) => e.clave)
    expect(claves).toEqual(['sobre', 'envios', 'devoluciones', 'contacto', 'blog', 'terminos', 'privacidad', 'cookies'])
    expect(enlacesFooter(2).find((e) => e.clave === 'blog')?.to).toBe('/blog')
  })
})
