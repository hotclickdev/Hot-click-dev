/**
 * El proyecto prueba en Node, sin DOM. Este mini-montaje guarda los hooks del componente entre pintados para poder
 * tocar sus botones de verdad y desmontarlo. Un singleton por archivo de prueba: vitest aísla módulos por archivo.
 */
const celdas: unknown[] = []
const limpiezas = new Map<number, () => void>()
let i = 0

export const hooksMontaje = {
  reiniciar() { celdas.length = 0; limpiezas.clear(); i = 0 },
  nuevoPintado() { i = 0 },
  desmontar() { for (const limpiar of limpiezas.values()) limpiar(); limpiezas.clear() },
  valor(n: number) { return celdas[n] },
  useState(inicial: unknown) {
    const n = i++
    if (!(n in celdas)) celdas[n] = typeof inicial === 'function' ? (inicial as () => unknown)() : inicial
    return [celdas[n], (nuevoValor: unknown) => { celdas[n] = nuevoValor }]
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
