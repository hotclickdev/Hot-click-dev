import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import api from '@/services/api'
import useAuthStore from '@/store/authStore'
import { formatMontoMoneda } from '@/utils/format'
import { vistaMensualidad, type VistaMensualidad } from '@/features/billing/mensualidadEmprendedor'

/**
 * Aviso de la mensualidad opcional del plan Emprendedor. Solo pinta lo que el backend manda en
 * `emprendedorMensual` (con el interruptor apagado no llega nada y no se muestra nada). Solo para el dueño.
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
      className="px-4 py-2.5 text-sm text-white" style={{ backgroundColor: '#78350f', borderBottom: '1px solid #d97706' }}>
      {t(vista.clave, { monto, dias: vista.dias })}
    </div>
  )
}
