import { describe, expect, it } from 'vitest'
import { etiquetaParecido, leerRespuestaFoto, productoParaTarjeta, validarFoto } from './busquedaFoto'

describe('leerRespuestaFoto', () => {
  it('toma etiquetas sin repetir y normaliza los productos', () => {
    const r = leerRespuestaFoto({
      analisis: { etiquetaPrincipal: 'Sillón', categoria: 'sillón' },
      productos: [{ id: 272, nombre: 'Sillón de sala verde', precio: 32000, imagenUrl: 'x.jpg', similarity: 91 }, { nombre: 'sin id' }],
      encontrado: true,
    })
    expect(r.etiquetas).toEqual(['Sillón'])
    expect(r.productos).toEqual([{ id: 272, nombre: 'Sillón de sala verde', precio: 32000, imagenUrl: 'x.jpg', similitud: 91, tienda: null, categoria: null }])
  })

  it('lee la tienda y la categoría que manda search-by-image (P11)', () => {
    const r = leerRespuestaFoto({
      analisis: { etiquetaPrincipal: 'Silla', categoria: 'Muebles' },
      productos: [{ id: 10, nombre: 'Silla', precio: 5000, imagenUrl: null, similarity: 74, empresaNombre: 'Casa Luna', categoria: 'Muebles' }],
      encontrado: true,
    })
    expect(r.productos[0]).toMatchObject({ tienda: 'Casa Luna', categoria: 'Muebles' })
    expect(etiquetaParecido(r.productos[0], r.categoriaDetectada)).toBe('mismaCategoria')
  })

  it('tolera una respuesta vacía o rara', () => {
    expect(leerRespuestaFoto(null)).toEqual({ categoriaDetectada: '', etiquetas: [], productos: [], limite: null, analisisDisponible: true, bajaConfianza: false, encargos: null })
  })
})

describe('etiquetaParecido', () => {
  const base = { id: 1, nombre: 'x', precio: 1, imagenUrl: null, tienda: null }
  it('muy parecido desde el umbral de similitud', () => {
    expect(etiquetaParecido({ ...base, similitud: 80, categoria: null }, 'Sillón')).toBe('muyParecido')
  })
  it('misma categoría si coincide con la detectada, relacionado si no', () => {
    expect(etiquetaParecido({ ...base, similitud: 60, categoria: 'sillón' }, 'Sillón')).toBe('mismaCategoria')
    expect(etiquetaParecido({ ...base, similitud: 60, categoria: 'Hogar' }, 'Sillón')).toBe('relacionado')
    expect(etiquetaParecido({ ...base, similitud: 60, categoria: null }, '')).toBe('relacionado')
  })
})

describe('validarFoto (mismas reglas que search-by-image)', () => {
  it('acepta JPG, PNG, WebP y GIF de hasta 5 MB', async () => {
    const { validarFoto, FOTO_MAX_BYTES } = await import('./busquedaFoto')
    expect(validarFoto({ type: 'image/jpeg', size: 1000 })).toBe('ok')
    expect(validarFoto({ type: 'image/png', size: FOTO_MAX_BYTES })).toBe('ok')
    expect(validarFoto({ type: 'image/webp', size: 10 })).toBe('ok')
    expect(validarFoto({ type: 'image/gif', size: 10 })).toBe('ok')
  })

  it('rechaza otros formatos y fotos de más de 5 MB', async () => {
    const { validarFoto, FOTO_MAX_BYTES } = await import('./busquedaFoto')
    expect(validarFoto({ type: 'image/heic', size: 10 })).toBe('formato')
    expect(validarFoto({ type: 'application/pdf', size: 10 })).toBe('formato')
    expect(validarFoto({ type: '', size: 10 })).toBe('formato')
    expect(validarFoto({ type: 'image/jpeg', size: FOTO_MAX_BYTES + 1 })).toBe('pesada')
  })
})

describe('leerRespuestaFoto · cupo diario agotado', () => {
  it('lee el aviso y solo deja botones seguros', () => {
    const r = leerRespuestaFoto({
      analisis: {}, productos: [], encontrado: false,
      mensaje: 'Llegaste al límite de consultas con el asistente por hoy.',
      acciones: [
        { tipo: 'buscar', label: 'Buscar productos', url: '/productos' },
        { tipo: 'whatsapp', label: 'WhatsApp', url: 'https://wa.me/50600000010' },
        { tipo: 'whatsapp', label: 'Malo', url: 'javascript:alert(1)' },
      ],
    })
    expect(r.limite?.mensaje).toBe('Llegaste al límite de consultas con el asistente por hoy.')
    expect(r.limite?.acciones.map((a) => a.tipo)).toEqual(['buscar', 'whatsapp'])
  })

  it('una respuesta normal no trae aviso', () => {
    expect(leerRespuestaFoto({ analisis: {}, productos: [], encontrado: false }).limite).toBeNull()
    expect(leerRespuestaFoto({ productos: [{ id: 1, nombre: 'x' }], mensaje: 'hola', acciones: [] }).limite).toBeNull()
  })
})

describe('búsqueda por foto: validación, disponibilidad y tarjeta', () => {
  it('rechaza archivos vacíos, de otro formato o de más de 5 MB', () => {
    expect(validarFoto({ type: 'image/png', size: 0 })).toBe('vacia')
    expect(validarFoto({ type: 'application/pdf', size: 100 })).toBe('formato')
    expect(validarFoto({ type: 'image/jpeg', size: 6 * 1024 * 1024 })).toBe('pesada')
    expect(validarFoto({ type: 'image/webp', size: 1000 })).toBe('ok')
  })

  it('analisisDisponible solo es false cuando el backend lo dice (backends viejos no lo mandan)', () => {
    expect(leerRespuestaFoto({ analisis: {}, productos: [], analisisDisponible: false }).analisisDisponible).toBe(false)
    expect(leerRespuestaFoto({ analisis: {}, productos: [] }).analisisDisponible).toBe(true)
    expect(leerRespuestaFoto(null).analisisDisponible).toBe(true)
  })

  it('productoParaTarjeta arma lo que usa ProductCard', () => {
    const p = productoParaTarjeta({ id: '7', nombre: 'Taza', precio: 4500, imagenUrl: null, similitud: 80, tienda: 'Casa Luna', categoria: 'Hogar' })
    expect(p).toMatchObject({ id: 7, nombre: 'Taza', precio: 4500, imagenUrl: '', empresaNombre: 'Casa Luna' })
  })
})
