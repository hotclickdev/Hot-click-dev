import { useTranslation } from 'react-i18next'
import { useNavigate } from 'react-router-dom'
import useRutaPanel from '@/app/useRutaPanel'
import { rutaTuPlan } from './membresiaVenta'

/**
 * H-37: aviso para un negocio aprobado sin membresía pagada. Puede preparar la tienda, pero caja y pedidos
 * quedan bloqueados hasta pagar. El botón lleva a «Tu plan» (no aparece para quien no administra el plan).
 */
export default function AvisoMembresiaVender({ className = '' }: { className?: string }) {
  const { t } = useTranslation()
  const navigate = useNavigate()
  const ruta = rutaTuPlan(useRutaPanel())

  return (
    <div role="alert"
      className={`rounded-2xl border p-4 ${className}`}
      style={{ backgroundColor: 'var(--hc-surface-2)', borderColor: 'var(--hc-border)' }}>
      <p className="text-sm font-semibold text-[var(--hc-text)]">{t('membresiaVenta.titulo')}</p>
      <p className="mt-1 text-xs text-[var(--hc-muted)]">{t('membresiaVenta.detalle')}</p>
      {ruta ? (
        <button type="button" onClick={() => navigate(ruta)}
          className="mt-3 rounded-xl px-4 py-2 text-sm font-semibold text-white"
          style={{ backgroundColor: 'var(--hc-accent)' }}>
          {t('membresiaVenta.verPlan')}
        </button>
      ) : null}
    </div>
  )
}
