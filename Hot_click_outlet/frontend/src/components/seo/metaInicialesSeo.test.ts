import { describe, expect, it } from 'vitest'
import { claveSeo, marcarMetaIniciales, quitarMetaInicialesDuplicadas } from './metaInicialesSeo'

/** <head> mínimo (los tests corren en entorno node, sin DOM). */
class Nodo {
  parent: Cabeza | null = null
  private attrs = new Map<string, string>()
  constructor(public tagName: string, attrs: Record<string, string> = {}) {
    for (const [k, v] of Object.entries(attrs)) this.attrs.set(k, v)
  }
  getAttribute(k: string) { return this.attrs.get(k) ?? null }
  hasAttribute(k: string) { return this.attrs.has(k) }
  setAttribute(k: string, v: string) { this.attrs.set(k, v) }
  remove() { this.parent?.quitar(this) }
}
class Cabeza {
  nodos: Nodo[] = []
  get children() { return this.nodos }
  agregar(...n: Nodo[]) { for (const x of n) { x.parent = this; this.nodos.push(x) } }
  quitar(n: Nodo) { this.nodos = this.nodos.filter((x) => x !== n) }
}

const canonical = (href: string) => new Nodo('LINK', { rel: 'canonical', href })
const meta = (name: string, content: string) => new Nodo('META', { name, content })
const deReact = (n: Nodo) => Object.assign(n, { __reactFiber$abc: {} })

function cabezaServida(): Cabeza {
  const head = new Cabeza()
  head.agregar(
    new Nodo('META', { charset: 'UTF-8' }),
    new Nodo('TITLE'),
    meta('description', 'genérica de la home'),
    meta('robots', 'index, follow'),
    canonical('https://hotclick.lat/'),
    new Nodo('META', { property: 'og:url', content: 'https://hotclick.lat/' }),
    new Nodo('LINK', { rel: 'alternate', hreflang: 'es-CR', href: 'https://hotclick.lat/' }),
    new Nodo('LINK', { rel: 'stylesheet', href: '/x.css' }),
  )
  marcarMetaIniciales(head as unknown as HTMLHeadElement)
  return head
}

const quitar = (head: Cabeza) => quitarMetaInicialesDuplicadas(head as unknown as HTMLHeadElement)
const de = (head: Cabeza, clave: string) => head.nodos.filter((n) => claveSeo(n as unknown as Element) === clave)

describe('metas SEO iniciales (QA 2026-11-30, B2)', () => {
  it('reconoce solo las etiquetas que la página reemplaza', () => {
    expect(claveSeo(canonical('x') as unknown as Element)).toBe('link:canonical')
    expect(claveSeo(meta('robots', 'x') as unknown as Element)).toBe('meta:name:robots')
    expect(claveSeo(new Nodo('META', { property: 'og:title' }) as unknown as Element)).toBe('meta:property:og:title')
    expect(claveSeo(new Nodo('LINK', { rel: 'stylesheet' }) as unknown as Element)).toBeNull()
    expect(claveSeo(new Nodo('META', { charset: 'UTF-8' }) as unknown as Element)).toBeNull()
  })

  it('sin metas de la página, quedan las del HTML (una de cada una)', () => {
    const head = cabezaServida()
    expect(quitar(head)).toBe(0)
    expect(de(head, 'link:canonical')).toHaveLength(1)
  })

  it('/productos: un solo canonical, el de la ruta, y una sola description', () => {
    const head = cabezaServida()
    head.agregar(deReact(canonical('https://hotclick.lat/productos')), deReact(meta('description', 'catálogo')))
    quitar(head)
    expect(de(head, 'link:canonical').map((n) => n.getAttribute('href'))).toEqual(['https://hotclick.lat/productos'])
    expect(de(head, 'meta:name:description').map((n) => n.getAttribute('content'))).toEqual(['catálogo'])
    // Lo que la página no pinta se conserva.
    expect(de(head, 'meta:property:og:url')).toHaveLength(1)
    expect(head.nodos.some((n) => n.getAttribute('rel') === 'stylesheet')).toBe(true)
  })

  it('/terminos: robots coherente (solo noindex)', () => {
    const head = cabezaServida()
    head.agregar(deReact(meta('robots', 'noindex, follow')))
    quitar(head)
    expect(de(head, 'meta:name:robots').map((n) => n.getAttribute('content'))).toEqual(['noindex, follow'])
  })

  it('nunca quita una etiqueta que maneja React, aunque venga del HTML', () => {
    const head = cabezaServida()
    deReact(de(head, 'meta:name:description')[0])
    head.agregar(deReact(meta('description', 'otra')))
    quitar(head)
    expect(de(head, 'meta:name:description')).toHaveLength(2)
  })
})
