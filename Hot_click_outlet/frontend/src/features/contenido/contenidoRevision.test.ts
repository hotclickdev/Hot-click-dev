import { describe, expect, it } from 'vitest'
import type { ContenidoEnRevision } from '@/services/contenidoService'
import { faltanPorCargar, unirPaginas } from './revisionPaginas'

function item(id: number): ContenidoEnRevision {
  return {
    contenido: {
      id, empresaId: 1, tipo: 'DETRAS', titulo: `T${id}`, intro: 'I', pasos: [], imagenes: [], videoUrl: null,
      videoClave: null, videoArchivoUrl: null, videoEnRevision: false, posterUrl: null, productoIds: [],
      estado: 'EN_REVISION', motivo: null, vistas: 0, publicadoEn: null, creadoEn: '', actualizadoEn: '',
    },
    videoRevisionUrl: null,
    posterRevisionUrl: null,
  } as unknown as ContenidoEnRevision
}

describe('unirPaginas', () => {
  it('sin páginas no une nada', () => {
    expect(unirPaginas([])).toEqual([])
  })

  it('une las páginas en orden y quita los ids repetidos conservando la primera aparición', () => {
    const unidas = unirPaginas([
      [1, 2, 3, 4, 5].map(item),
      [4, 5, 6, 7].map(item),
      [6, 6, 7, 8].map(item),
    ])
    expect(unidas.map((it) => it.contenido.id)).toEqual([1, 2, 3, 4, 5, 6, 7, 8])
  })

  it('una página llena sin repetidos se conserva completa', () => {
    const pagina = Array.from({ length: 50 }, (_, i) => item(i + 1))
    const unidas = unirPaginas([pagina])
    expect(unidas).toHaveLength(50)
    expect(unidas.map((it) => it.contenido.id)).toEqual(Array.from({ length: 50 }, (_, i) => i + 1))
  })

  it('la misma página dos veces no duplica items', () => {
    const pagina = Array.from({ length: 50 }, (_, i) => item(i + 1))
    expect(unirPaginas([pagina, pagina])).toHaveLength(50)
  })
})

describe('faltanPorCargar', () => {
  it('con 0 cargados y total 0 ya no falta nada', () => {
    expect(faltanPorCargar(0, 0)).toBe(false)
  })

  it('50 de 50 no ofrece cargar más y 50 de 73 sí', () => {
    expect(faltanPorCargar(50, 50)).toBe(false)
    expect(faltanPorCargar(50, 73)).toBe(true)
  })

  it('con el total ausente o inválido no ofrece cargar más', () => {
    expect(faltanPorCargar(50, null)).toBe(false)
    expect(faltanPorCargar(50, undefined)).toBe(false)
    expect(faltanPorCargar(50, Number.NaN)).toBe(false)
  })
})
