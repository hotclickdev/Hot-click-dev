import { useEffect, useState, useSyncExternalStore } from 'react'
import { trasCargaInactiva } from '@/app/swUpdate'

/** Si nadie toca la página, las piezas diferidas bajan igual pasado este rato desde la carga. */
const ESPERA_SIN_INTERACCION_MS = 10_000
const EVENTOS = ['pointerdown', 'touchstart', 'keydown'] as const

let interactuo = false
let escuchando = false
const suscriptores = new Set<() => void>()

function marcar() {
  if (interactuo) return
  interactuo = true
  EVENTOS.forEach((ev) => globalThis.removeEventListener(ev, marcar, true))
  // Se atiende primero el toque del usuario; la descarga arranca cuando el hilo principal queda libre.
  trasCargaInactiva(() => suscriptores.forEach((avisar) => avisar()))
}

function suscribir(avisar: () => void) {
  suscriptores.add(avisar)
  if (!escuchando) {
    escuchando = true
    EVENTOS.forEach((ev) => globalThis.addEventListener(ev, marcar, { capture: true, passive: true }))
    trasCargaInactiva(() => { setTimeout(marcar, ESPERA_SIN_INTERACCION_MS) })
  }
  return () => { suscriptores.delete(avisar) }
}

/** true desde el primer toque, clic o tecla (o a los 10 s): momento de bajar lo que no hace falta para el primer pintado. */
export function useHuboInteraccion(): boolean {
  return useSyncExternalStore(suscribir, () => interactuo, () => false)
}

/**
 * Baja un módulo cuando `activo` pasa a true. A diferencia de `React.lazy`, un fallo de red no tumba la pantalla:
 * devuelve `fallo`. No se reintenta: el navegador recuerda el import fallido hasta recargar (ver `useAvisoCargaFallida`).
 * `importar` debe ser una función fija (fuera del componente).
 */
export function useModuloDiferido<T>(importar: () => Promise<T>, activo: boolean) {
  const [estado, setEstado] = useState<{ modulo: T | null; fallo: boolean }>({ modulo: null, fallo: false })
  const cargado = estado.modulo !== null
  useEffect(() => {
    if (!activo || cargado) return undefined
    let vigente = true
    importar().then(
      (modulo) => { if (vigente) setEstado({ modulo, fallo: false }) },
      () => { if (vigente) setEstado({ modulo: null, fallo: true }) },
    )
    return () => { vigente = false }
  }, [importar, activo, cargado])
  return estado
}
