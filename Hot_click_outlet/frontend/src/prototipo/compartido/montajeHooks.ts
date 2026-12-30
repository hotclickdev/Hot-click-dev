/**
 * Mini-montaje de hooks para probar componentes en Node, sin DOM. Los tests reemplazan `useState`, `useRef` y
 * `useEffect` de React con estos sustitutos que guardan las celdas entre pintados, así se puede abrir y cerrar de verdad.
 */
const celdas: unknown[] = []
const limpiezas = new Map<number, () => void>()
let i = 0

export const hooks = {
  reiniciar() { celdas.length = 0; limpiezas.clear(); i = 0 },
  nuevoPintado() { i = 0 },
  desmontar() { for (const limpiar of limpiezas.values()) limpiar(); limpiezas.clear() },
  useState(inicial: unknown) {
    const n = i++
    if (!(n in celdas)) celdas[n] = typeof inicial === 'function' ? (inicial as () => unknown)() : inicial
    return [celdas[n], (valor: unknown) => { celdas[n] = valor }]
  },
  useRef(inicial: unknown) {
    const n = i++
    if (!(n in celdas)) celdas[n] = { current: inicial }
    return celdas[n]
  },
  useEffect(efecto: () => (() => void) | void, deps: readonly unknown[]) {
    const n = i++
    const previas = celdas[n] as readonly unknown[] | undefined
    if (previas?.every((d, k) => Object.is(d, deps[k]))) return
    limpiezas.get(n)?.()
    limpiezas.delete(n)
    celdas[n] = deps
    const limpiar = efecto()
    if (limpiar) limpiezas.set(n, limpiar)
  },
}
