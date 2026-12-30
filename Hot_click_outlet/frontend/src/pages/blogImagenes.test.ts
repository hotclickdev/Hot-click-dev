import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { describe, expect, it } from 'vitest'
import { ANCHOS_PROXY } from '@/utils/imageUtils'

/**
 * El blog no debe descargar la foto original completa: las tres fotos
 * (destacada, miniaturas y portada del artículo) pasan por ImagenLiviana,
 * que pide al proxy anchos permitidos y cae a la original si algo falla.
 */
const ARCHIVOS = [
  'pages/BlogPage.tsx',
  'pages/BlogPostPage.tsx',
] as const

function fuenteSinComentarios(rel: string): string {
  return readFileSync(resolve(__dirname, '..', rel), 'utf8')
    .replace(/\{\/\*[\s\S]*?\*\/\}/g, '')
    .replace(/\/\*[\s\S]*?\*\//g, '')
    .replace(/^\s*\/\/.*$/gm, '')
}

function anchosUsados(fuente: string): number[][] {
  return [...fuente.matchAll(/anchos=\{\[([^\]]*)\]\}/g)].map(m =>
    [...m[1].matchAll(/\d+/g)].map(Number),
  )
}

describe('fotos del blog livianas', () => {
  it.each(ARCHIVOS)('%s no pinta <img> directo', (rel) => {
    expect(fuenteSinComentarios(rel)).not.toMatch(/<img[\s>]/)
  })

  it.each(ARCHIVOS)('%s pide solo anchos del proxy', (rel) => {
    const listas = anchosUsados(fuenteSinComentarios(rel))
    expect(listas.length).toBe(rel.includes('BlogPage') ? 2 : 1)
    for (const lista of listas) {
      expect(lista.length).toBeGreaterThan(0)
      for (const ancho of lista) expect(ANCHOS_PROXY).toContain(ancho)
    }
  })
})

describe('BlogPage', () => {
  const fuente = fuenteSinComentarios('pages/BlogPage.tsx')

  it('destacada: 480/640/960, sizes de la tarjeta y eager', () => {
    expect(fuente).toContain('anchos={[480, 640, 960]}')
    expect(fuente).toContain('sizes="(min-width: 1024px) 720px, calc(100vw - 32px)"')
    expect(fuente).toContain('loading="eager"')
  })

  it('miniaturas: 80/160, sizes 96px y lazy', () => {
    expect(fuente).toContain('anchos={[80, 160]}')
    expect(fuente).toContain('sizes="96px"')
    expect(fuente).toContain('loading="lazy"')
  })

  it('conserva el recuadro gris cuando no hay foto (destacada y fila)', () => {
    expect([...fuente.matchAll(/bg-hc-n-100/g)]).toHaveLength(2)
  })
})

describe('BlogPostPage', () => {
  const fuente = fuenteSinComentarios('pages/BlogPostPage.tsx')

  it('portada: 480/800/1200, sizes de la columna y prioridad alta', () => {
    expect(fuente).toContain('anchos={[480, 800, 1200]}')
    expect(fuente).toContain('sizes="(min-width: 1024px) 720px, 100vw"')
    expect(fuente).toContain('fetchPriority="high"')
    expect(fuente).toContain('loading="eager"')
  })

  it('conserva el texto alternativo con el título', () => {
    expect(fuente).toContain('alt={post.titulo}')
  })
})
