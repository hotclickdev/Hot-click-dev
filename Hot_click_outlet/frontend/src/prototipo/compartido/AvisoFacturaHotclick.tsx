import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { facturaNegocioService, datosDe, type FacturaNegocio, type ResumenFacturaHotclick } from '@/services/facturaNegocioService'
import useAuthStore from '@/store/authStore'
import { puede } from '@/utils/capacidades'
import { sePuedeSubir, textoAvisoPanel } from '@/utils/facturaNegocio'

/** Aviso del panel mientras el negocio debe la factura de la quincena a HotClick. */
export default function AvisoFacturaHotclick({ to, className = '' }: Readonly<{ to: string; className?: string }>) {
  const [pendiente, setPendiente] = useState<FacturaNegocio | null>(null)
  // N-029: la factura a HotClick es dinero del dueño; el equipo no la pide (el servidor respondería 403).
  const verDinero = puede(useAuthStore((s) => s.capacidades), 'dinero')

  useEffect(() => {
    if (!verDinero) return
    let vivo = true
    facturaNegocioService.resumen()
      .then((r) => {
        const d = datosDe<ResumenFacturaHotclick>(r)
        const p = d?.leCorrespondeFacturar ? d.pendiente : null
        if (vivo) setPendiente(p && sePuedeSubir(p.estado) ? p : null)
      })
      .catch(() => { if (vivo) setPendiente(null) })
    return () => { vivo = false }
  }, [verDinero])

  if (!verDinero || !pendiente) return null
  return (
    <section aria-label="Factura a HotClick"
      className={`flex w-full flex-wrap items-center gap-3 rounded-[14px] border border-hc-n-200 bg-hc-surface p-4 ${className}`}>
      <p className="min-w-0 flex-1 text-sm font-bold text-hc-n-900">{textoAvisoPanel(pendiente.diasRestantes, pendiente.estado)}</p>
      <Link to={to}
        className="inline-flex h-12 items-center justify-center rounded-xl bg-hc-primary-boton hover:bg-hc-primary-boton-hover active:bg-hc-primary-boton-press px-4 text-[15px] font-semibold text-white">
        Subir factura
      </Link>
    </section>
  )
}
