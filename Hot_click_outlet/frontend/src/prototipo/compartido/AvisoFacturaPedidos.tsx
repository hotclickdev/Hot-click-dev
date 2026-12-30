import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { facturaPedidoService, resumenFacturaPedidos } from '@/services/facturaPedidoService'
import useAuthStore from '@/store/authStore'
import { puede } from '@/utils/capacidades'
import { avisoPanel } from '@/utils/facturaPedido'

/** Aviso del panel: compradores que pidieron factura, pago pendiente o negocio en pausa. Siempre activo con la regla encendida. */
export default function AvisoFacturaPedidos({ to, className = '' }: Readonly<{ to: string; className?: string }>) {
  const [texto, setTexto] = useState<string | null>(null)
  // N-029: el aviso lleva a Mi dinero (solo dueño) y el recargo es dinero del dueño; el equipo no lo pide.
  const verDinero = puede(useAuthStore((s) => s.capacidades), 'dinero')

  useEffect(() => {
    if (!verDinero) return
    let vivo = true
    facturaPedidoService.resumen()
      .then((r) => { if (vivo) setTexto(avisoPanel(resumenFacturaPedidos(r))) })
      .catch(() => { if (vivo) setTexto(null) })
    return () => { vivo = false }
  }, [verDinero])

  if (!verDinero || !texto) return null
  return (
    <section aria-label="Facturas de pedidos" role="status"
      className={`flex w-full flex-wrap items-center gap-3 rounded-[14px] border border-hc-n-200 bg-hc-surface p-4 ${className}`}>
      <p className="min-w-0 flex-1 text-sm font-bold text-hc-n-900">{texto}</p>
      <Link to={to}
        className="inline-flex h-12 items-center justify-center rounded-xl bg-hc-primary-boton hover:bg-hc-primary-boton-hover active:bg-hc-primary-boton-press px-4 text-[15px] font-semibold text-white">
        Ver facturas
      </Link>
    </section>
  )
}
