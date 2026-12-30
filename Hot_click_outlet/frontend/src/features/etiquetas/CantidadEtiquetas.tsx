import { useState } from 'react'
import { MAX_POR_PRODUCTO, limitarCantidad } from './etiquetasHelpers'

type Props = Readonly<{ cantidad: number | undefined; etiquetaAria: string; onCambio: (cantidad: number) => void }>

/** Cantidad por producto. Mientras se escribe puede quedar vacía; al salir vuelve a la última cantidad válida. */
export default function CantidadEtiquetas({ cantidad, etiquetaAria, onCambio }: Props) {
  const [borrador, setBorrador] = useState<string | null>(null)

  function escribir(texto: string) {
    setBorrador(texto)
    if (Number(texto) >= 1) onCambio(limitarCantidad(Number(texto)))
  }

  return (
    <input
      type="number"
      inputMode="numeric"
      min={1}
      max={MAX_POR_PRODUCTO}
      value={borrador ?? cantidad ?? ''}
      disabled={cantidad === undefined}
      aria-label={etiquetaAria}
      onChange={(e) => escribir(e.target.value)}
      onBlur={() => setBorrador(null)}
      className="min-h-11 w-20 rounded-[10px] border border-hc-border bg-hc-surface px-2 text-center text-sm text-hc-text disabled:opacity-40"
    />
  )
}
