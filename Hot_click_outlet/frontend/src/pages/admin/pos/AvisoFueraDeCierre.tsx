import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { posService } from '@/services/posService'
import { filasHistorialPos } from './historialPos'
import { formatMiles } from '@/utils/format'

type CobroFueraDeCierre = {
  turnoId: number
  fechaCierre: string
  fechaPago: string
  metodoPago: string
  monto: number
  numeroPedido: string | null
}

/** D-738: cobros QR que llegaron con la caja ya cerrada. Solo informa; no cambia totales. */
export default function AvisoFueraDeCierre({ fmtFecha }: Readonly<{ fmtFecha: (d: string) => string }>) {
  const { t } = useTranslation()
  const [cobros, setCobros] = useState<CobroFueraDeCierre[]>([])
  const [fallo, setFallo] = useState(false)

  useEffect(() => {
    posService.getFueraDeCierre()
      .then((res: unknown) => setCobros(filasHistorialPos<CobroFueraDeCierre>(res)))
      .catch(() => setFallo(true))
  }, [])

  // Si la consulta falla se dice: callar se leería como «no hay cobros pendientes».
  if (fallo) {
    return <p role="status" className="text-xs" style={{ color: 'var(--hc-muted)' }}>{t('pos.historial.fueraCierreError')}</p>
  }
  if (cobros.length === 0) return null

  return (
    <section role="status" className="rounded-xl p-4 space-y-2"
      style={{ backgroundColor: 'var(--hc-warning-bg)', border: '1px solid var(--hc-warning)' }}>
      <h2 className="text-sm font-bold" style={{ color: 'var(--hc-warning)' }}>{t('pos.historial.fueraCierreTitulo')}</h2>
      <p className="text-xs" style={{ color: 'var(--hc-text)' }}>{t('pos.historial.fueraCierreDetalle')}</p>
      <ul className="space-y-1 max-h-48 overflow-y-auto">
        {cobros.map((c, i) => (
          <li key={`${c.turnoId}-${c.fechaPago}-${i}`} className="flex justify-between gap-3 text-xs" style={{ color: 'var(--hc-text)' }}>
            <span>
              {fmtFecha(c.fechaPago)} · {c.metodoPago}
              {c.numeroPedido ? ` · ${c.numeroPedido}` : ''}
              {' · '}{t('pos.historial.fueraCierreCerrado', { fecha: fmtFecha(c.fechaCierre) })}
            </span>
            <span className="font-semibold whitespace-nowrap">₡{formatMiles(c.monto)}</span>
          </li>
        ))}
      </ul>
    </section>
  )
}
