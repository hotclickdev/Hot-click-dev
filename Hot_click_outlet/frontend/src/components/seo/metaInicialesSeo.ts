/**
 * QA 2026-11-30 (B2): el index.html trae un bloque SEO fijo (title, description, robots, canonical, og, twitter,
 * hreflang) y el servidor lo reescribe en algunas rutas. Con React 19, react-helmet-async ya no reemplaza esas
 * etiquetas: React agrega las de la página al <head> y quedaban dos canonical (el primero, el de la home), dos
 * description y robots contradictorios ("index" y "noindex").
 *
 * Regla: las etiquetas que venían en el HTML al cargar son el valor por defecto. Cuando la página pinta su propia
 * etiqueta del mismo tipo, la inicial se quita. Nunca se toca una etiqueta que React maneja.
 */

const MARCA_INICIAL = 'data-hc-seo-inicial'

/** Tipo de etiqueta SEO ("canonical", "meta:name:description"...), o null si no es una que la página reemplace. */
export function claveSeo(el: Element): string | null {
  const tag = el.tagName.toLowerCase()
  if (tag === 'title') return 'title'
  if (tag === 'meta') {
    const name = el.getAttribute('name')?.toLowerCase()
    if (name === 'description' || name === 'robots' || name?.startsWith('twitter:')) return `meta:name:${name}`
    const property = el.getAttribute('property')?.toLowerCase()
    if (property?.startsWith('og:')) return `meta:property:${property}`
    return null
  }
  if (tag === 'link') {
    const rel = el.getAttribute('rel')?.toLowerCase()
    if (rel === 'canonical') return 'link:canonical'
    const hreflang = el.getAttribute('hreflang')?.toLowerCase()
    if (rel === 'alternate' && hreflang) return `link:alternate:${hreflang}`
  }
  return null
}

function manejadaPorReact(el: Element): boolean {
  return Object.keys(el).some((k) => k.startsWith('__react'))
}

/** Marca las etiquetas SEO que trae el HTML servido. Se llama una vez, antes de montar React. */
export function marcarMetaIniciales(head: HTMLHeadElement): void {
  for (const el of Array.from(head.children)) {
    if (claveSeo(el)) el.setAttribute(MARCA_INICIAL, '')
  }
}

/** Quita cada etiqueta inicial cuya clave ya pintó la página. Devuelve cuántas quitó. */
export function quitarMetaInicialesDuplicadas(head: HTMLHeadElement): number {
  const hijos = Array.from(head.children)
  const clavesDeLaPagina = new Set<string>()
  for (const el of hijos) {
    const clave = claveSeo(el)
    if (clave && !el.hasAttribute(MARCA_INICIAL)) clavesDeLaPagina.add(clave)
  }
  let quitadas = 0
  for (const el of hijos) {
    const clave = claveSeo(el)
    if (!clave || !el.hasAttribute(MARCA_INICIAL) || !clavesDeLaPagina.has(clave) || manejadaPorReact(el)) continue
    el.remove()
    quitadas++
  }
  return quitadas
}

/** Marca las iniciales y vigila el <head>: cada vez que la página agrega etiquetas, se quitan las iniciales repetidas. */
export function instalarDepuracionMetaSeo(doc: Document = document): MutationObserver | null {
  const head = doc.head
  if (!head || typeof MutationObserver === 'undefined') return null
  marcarMetaIniciales(head)
  const observador = new MutationObserver(() => { quitarMetaInicialesDuplicadas(head) })
  observador.observe(head, { childList: true })
  return observador
}
