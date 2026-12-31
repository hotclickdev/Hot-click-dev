import { lazy, type ComponentType } from 'react'
import { cargarTextosResto } from '@/i18n'

/**
 * `lazy()` para páginas que usan textos fuera del JS inicial: baja la página y los textos en paralelo y la muestra
 * cuando están los dos, así nunca se ve una clave sin traducir. Mientras tanto se ve el fallback de `Suspense` de siempre.
 */
// eslint-disable-next-line @typescript-eslint/no-explicit-any -- misma firma que React.lazy
export function lazyConTextos<T extends ComponentType<any>>(importar: () => Promise<{ default: T }>) {
  return lazy(() => Promise.all([importar(), cargarTextosResto()]).then(([modulo]) => modulo))
}
