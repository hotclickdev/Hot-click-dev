import { beforeEach, describe, expect, it, vi } from 'vitest'

const llamadas: unknown[][] = []
let falla = false
// Función simple (no vi.fn): el espía de vitest enlaza su propia cadena a la promesa rechazada.
vi.mock('@/services/productService', () => ({
  productService: {
    uploadMiniatura: (...a: unknown[]) => {
      llamadas.push(a)
      return falla ? Promise.reject(new Error('400')) : Promise.resolve({})
    },
  },
}))

import { subirMiniaturaEnSegundoPlano } from './subirMiniatura'

const thumb = new File([new Uint8Array(5)], 't.webp', { type: 'image/webp' })

describe('subirMiniaturaEnSegundoPlano', () => {
  beforeEach(() => {
    llamadas.length = 0
    falla = false
  })

  it('sube la miniatura de una foto WebP', () => {
    subirMiniaturaEnSegundoPlano('https://b.example/productos/a.webp', thumb)
    expect(llamadas).toEqual([['https://b.example/productos/a.webp', thumb]])
  })

  it('no hace nada sin miniatura, con foto en revisión o con foto que no es WebP', () => {
    subirMiniaturaEnSegundoPlano('https://b.example/productos/a.webp', null)
    subirMiniaturaEnSegundoPlano('/api/public/imagenes/abc', thumb)
    subirMiniaturaEnSegundoPlano('https://b.example/productos/a.jpg', thumb)
    subirMiniaturaEnSegundoPlano(null, thumb)
    expect(llamadas).toHaveLength(0)
  })

  it('si la subida falla no rompe nada', async () => {
    falla = true
    expect(() => subirMiniaturaEnSegundoPlano('https://b.example/productos/a.webp', thumb)).not.toThrow()
    await new Promise((r) => setTimeout(r, 0))
    expect(llamadas).toHaveLength(1)
  })
})
