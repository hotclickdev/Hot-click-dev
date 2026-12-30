import type { ToastAccion, ToastType } from '@/components/ui/toast/marcoToast'

/** Mismo shape que acepta `toast` de `components/ui/Toast`; permite emitir avisos fuera de React. */
export type AvisoGlobal = {
  message: string
  type?: ToastType
  duration?: number
  accion?: ToastAccion
  seCierraSolo?: boolean
}

type EscuchaAviso = (aviso: AvisoGlobal) => void

const escuchas = new Set<EscuchaAviso>()

/** El contenedor de toasts se suscribe para mostrar avisos que nacen en servicios (p. ej. el interceptor de la API). */
export function escucharAvisos(escucha: EscuchaAviso): () => void {
  escuchas.add(escucha)
  return () => { escuchas.delete(escucha) }
}

export function emitirAviso(aviso: AvisoGlobal): void {
  for (const escucha of escuchas) escucha(aviso)
}
