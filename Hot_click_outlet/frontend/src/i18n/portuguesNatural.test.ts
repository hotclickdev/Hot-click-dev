import { describe, expect, it } from 'vitest'
import es from './locales/es.json'
import pt from './locales/pt.json'

type Nodo = { [clave: string]: Nodo | string }

function hojas(nodo: unknown, ruta = ''): [string, string][] {
  if (typeof nodo === 'string') return [[ruta, nodo]]
  if (!nodo || typeof nodo !== 'object') return []
  return Object.entries(nodo as Nodo).flatMap(([k, v]) => hojas(v, ruta ? `${ruta}.${k}` : k))
}

/**
 * Palabras que en portugués se escriben distinto: si aparecen en pt.json, quedó español sin traducir (N-055).
 * Los cognados válidos («Pedido», «Total», «Cancelar») no se listan.
 */
const SOLO_ESPANOL = /\b(el|los|las|del|y|pero|tienda|tiendas|vendedor debe suministrar|aceptación|ley|firmas|guardado|aliados|contraseña|dirección)\b/i

describe('N-055: pt.json en portugués de Brasil', () => {
  const textosEs = new Map(hojas(es))
  const iguales = hojas(pt).filter(([ruta, texto]) => textosEs.get(ruta) === texto)

  it('ningún texto idéntico al español contiene palabras que solo existen en español', () => {
    // «lang.name.es» es el nombre propio del idioma; los nombres de variable ({{tienda}}) no son texto visible.
    const visible = (texto: string) => texto.replace(/\{\{\w+\}\}/g, '')
    expect(iguales.filter(([ruta, texto]) => ruta !== 'lang.name.es' && SOLO_ESPANOL.test(visible(texto)))).toEqual([])
  })

  it('Continuar compra y el texto legal del vendedor están traducidos', () => {
    expect(pt.cart.continuar).toBe('Continuar a compra')
    expect(pt.cart.continuarPrecio).toBe('Continuar a compra · {{precio}}')
    expect(pt.compra.carrito.continuarTotal).toBe('Continuar a compra · {{total}}')
    expect(pt.negocioRapido.aceptar.legal).toMatch(/^O Vendedor deve fornecer/)
    expect(pt.negocioRapido.aceptar.legal).toContain('8454')
  })

  it('las variables de cada texto son las mismas que en español', () => {
    const variables = (s: string) => (s.match(/\{\{\w+\}\}/g) ?? []).sort()
    const distintas = hojas(pt).filter(([ruta, texto]) => {
      const original = textosEs.get(ruta)
      return original !== undefined && variables(original).join() !== variables(texto).join()
    })
    expect(distintas.filter(([ruta]) => /^(cart|compra|pos\.conteo|marcasV2|negocioRapido|multiImagePicker)\./.test(ruta))).toEqual([])
  })
})
