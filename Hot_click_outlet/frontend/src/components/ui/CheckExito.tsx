import { useEffect } from 'react'
import { confeti } from '@/utils/interacciones'
/** Check de «compra confirmada»: el aro aparece y el visto se dibuja (stroke). Sin movimiento queda dibujado. */
export default function CheckExito({ tamano = 72 }: { tamano?: number }) {
  useEffect(() => { confeti() }, [])
  return (
    <span className="hc-check-aro flex items-center justify-center rounded-full bg-hc-success-bg" style={{ width: tamano, height: tamano }}>
      <svg className="text-hc-success" viewBox="0 0 24 24" width={tamano / 2} height={tamano / 2} fill="none" stroke="currentColor" strokeWidth={2.4} strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
        <path className="hc-check-trazo" d="M5 12.5l4.5 4.5L19 7.5" />
      </svg>
    </span>
  )
}
