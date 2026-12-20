import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import api from '@/services/api'
import useAuthStore from '@/store/authStore'
import { formatMontoMoneda } from '@/utils/format'
import { vistaMensualidad, type VistaMensualidad } from '@/features/billing/mensualidadEmprendedor'

/**
 * Aviso de la mensualidad opcional del plan Emprendedor. Solo pinta lo que el backend manda en
 * `emprendedorMensual` (con el interruptor apagado no llega nada y no se muestra nada). Solo para el dueño.
 * El monto llega en CRC (el backend solo lo publica si coincide con el precio que verifica ONVO).
 * Es la única lectura de /billing/suscripcion en el layout (TrialBanner usa el store del tenant), no se duplica.
 */
export default function AvisoMensualidadEmprendedor() {
  const { t, i18n } = useTranslation()
  const userRole = useAuthStore((s) => s.userRole)
  const [vista, setVista] = useState<VistaMensualidad | null>(null)

  useEffect(() => {
    if (userRole !== 'EMPRENDEDOR') return
    let vivo = true
    api.get('/billing/suscripcion')
      .then(({ data }) => { if (vivo) setVista(vistaMensualidad(data)) })
      .catch(() => { if (vivo) setVista(null) })
    return () => { vivo = false }
  }, [userRole])

  if (!vista) return null
  const monto = formatMontoMoneda(vista.monto, vista.moneda, i18n.language)
  return (
    <div role="status" data-testid="aviso-mensualidad-emprendedor"
      className="border-b border-hc-warning bg-hc-warning-bg px-4 py-2.5 text-sm text-hc-warning">
      {t(vista.clave, { monto, count: vista.dias })}
    </div>
  )
}
