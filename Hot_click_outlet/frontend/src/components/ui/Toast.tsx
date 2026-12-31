import { createContext, useContext, useState, useCallback, useEffect, type ReactNode } from 'react'
import useAuthStore from '@/store/authStore'
import { useHuboInteraccion, useModuloDiferido } from '@/hooks/useModuloDiferido'
import { escucharAvisos, type AvisoGlobal } from '@/utils/avisosGlobales'
import { varianteDeRuta, type VariantePieza } from './varianteVisitante'
import { ContenidoToast } from './toast/ContenidoToast'
import { marcoToast, type ListaToastsProps, type ToastItem, type ToastType } from './toast/marcoToast'

/**
 * Un toast con acción queda hasta que lo cierren, salvo `seCierraSolo`: para acciones que también están en otro lado
 * (p. ej. «Ver pedido», que el header ya ofrece), así no se apilan avisos fijos.
 */
type ShowToastFn = (opts: AvisoGlobal) => void

const ToastContext = createContext<ShowToastFn | null>(null)

let toastId = 0

const importarListaAnimada = () => import('./toast/ListaToastsAnimada')

/** Misma lista sin animación: solo si sale un toast antes de que baje framer-motion (o si no se pudo bajar). */
function ListaToastsFija({ toasts, onCerrar }: ListaToastsProps) {
  return toasts.map((t) => <div key={t.id} {...marcoToast(t)}><ContenidoToast t={t} onCerrar={onCerrar} /></div>)
}

/**
 * Toasts según Brand Book cap. 7.5: esquina inferior izquierda, fondo neutro 900,
 * radio 12, 5 s (los errores persisten hasta que el usuario los descarte),
 * máximo 3 apilados, icono con color semántico + texto (el color nunca es el
 * único indicador, cap. 9). En móvil se elevan sobre el BottomNav.
 */
/**
 * `variantePorRuta` (solo `App`): cada toast toma la variante de la ruta en que se crea (visitante = Figma).
 * Sin la prop (tests, paneles sueltos) todos los toasts son clásicos. ⚠️ COMPARTIDO.
 */
export function ToastProvider({ children, variantePorRuta = false }: { children: ReactNode; variantePorRuta?: boolean }) {
  const [toasts, setToasts] = useState<ToastItem[]>([])

  const toast = useCallback<ShowToastFn>(({ message, type = 'info', duration = 5000, accion, seCierraSolo = false }) => {
    const id = ++toastId
    // ⚠️ COMPARTIDO: la variante se fija al crear el toast, según la ruta (visitante = Figma, paneles = clásica).
    const variante: VariantePieza = variantePorRuta
      ? varianteDeRuta(globalThis.location?.pathname ?? '/', useAuthStore.getState().userRole)
      : 'clasica'
    setToasts((prev) => [...prev, { id, message, type, accion, variante }].slice(-3))
    if (type !== 'error' && (!accion || seCierraSolo)) {
      const filterOut = (prev: ToastItem[]) => prev.filter((t) => t.id !== id)
      setTimeout(() => setToasts(filterOut), duration)
    }
  }, [variantePorRuta])

  useEffect(() => escucharAvisos((aviso) => toast(aviso)), [toast])

  const remove = (id: number) => setToasts((prev) => prev.filter((t) => t.id !== id))

  const { modulo } = useModuloDiferido(importarListaAnimada, useHuboInteraccion() || toasts.length > 0)
  // El cambio a la lista animada se hace sin toasts a la vista: así ninguno se vuelve a animar ni a anunciar.
  const [animada, setAnimada] = useState(false)
  if (modulo && !animada && toasts.length === 0) setAnimada(true)
  const Lista = modulo && animada ? modulo.default : ListaToastsFija

  return (
    <ToastContext.Provider value={toast}>
      {children}
      <div
        className="fixed left-4 z-[9999] flex flex-col gap-2 pointer-events-none
                   bottom-[calc(4.5rem+env(safe-area-inset-bottom,0px))] md:bottom-4"
        aria-live="polite"
      >
        <Lista toasts={toasts.filter((t) => t.variante !== 'figma')} onCerrar={remove} />
      </div>
      {/*
        Toasts del visitante (derivado de Figma `29:2036` y del aviso de versión nueva): tarjeta blanca de radio 14
        con borde n200, centrada abajo, ícono en círculo de color semántico claro, texto SemiBold 14 n900 y acción azul b600.
      */}
      <div
        className="pointer-events-none fixed left-1/2 z-[9999] flex w-[min(92vw,24rem)] -translate-x-1/2 flex-col gap-2 bottom-[calc(5rem+env(safe-area-inset-bottom,0px))] md:bottom-6"
        aria-live="polite"
      >
        <Lista toasts={toasts.filter((t) => t.variante === 'figma')} onCerrar={remove} />
      </div>
    </ToastContext.Provider>
  )
}

export function useToast() {
  const ctx = useContext(ToastContext)
  if (!ctx) throw new Error('useToast must be used inside ToastProvider')
  const showToast = (message: string, type: ToastType = 'info') => ctx({ message, type })
  return Object.assign(ctx, { showToast })
}
