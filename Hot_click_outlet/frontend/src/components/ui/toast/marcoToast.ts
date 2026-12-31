import type { CSSProperties } from 'react'
import type { VariantePieza } from '../varianteVisitante'

export type ToastType = 'success' | 'error' | 'warning' | 'info'

export type ToastAccion = { label: string; onClick: () => void }

export type ToastItem = {
  id: number
  message: string
  type: ToastType
  accion?: ToastAccion
  variante: VariantePieza
}

export type ListaToastsProps = { toasts: ToastItem[]; onCerrar: (id: number) => void }

const ESTILO_CLASICO: CSSProperties = {
  background: 'var(--hc-n-900)',
  color: '#FFFFFF',
  borderRadius: 12,
  boxShadow: 'var(--hc-shadow-3)',
}

/** Atributos de la tarjeta, iguales con y sin animación. */
export function marcoToast(t: ToastItem) {
  const role = t.type === 'error' ? 'alert' : 'status'
  if (t.variante === 'figma') {
    return {
      role,
      'data-variante': 'figma',
      className: 'pointer-events-auto flex items-center gap-[10px] rounded-[14px] border border-hc-n-200 bg-hc-n-0 px-[14px] py-3 leading-[normal] shadow-[0_8px_24px_rgba(20,23,28,0.12)]',
    }
  }
  return {
    role,
    className: 'pointer-events-auto flex items-start gap-3 px-4 py-3 max-w-[min(24rem,calc(100vw-2rem))]',
    style: ESTILO_CLASICO,
  }
}
