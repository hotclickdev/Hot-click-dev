import { useEffect } from 'react'
import { useTranslation } from 'react-i18next'
import useAuthStore from '@/store/authStore'
import useTenantStore from '@/store/tenantStore'
import { PLAN_LABELS } from '@/layouts/admin/adminSidebarTheme'

type Props = {
  /** compact = una línea; card = nombre + slug + plan */
  variante?: 'compact' | 'card'
  className?: string
}

/**
 * Chip visible: a qué negocio pertenece el vendedor autenticado.
 */
export default function NegocioPertenenciaChip({ variante = 'compact', className = '' }: Props) {
  const { t } = useTranslation()
  const empresaId = useAuthStore((s) => s.empresaId)
  const empresaNombre = useAuthStore((s) => s.empresaNombre)
  const empresaSlug = useAuthStore((s) => s.empresaSlug)
  const planNombre = useTenantStore((s) => s.planNombre)
  const loadTenantInfo = useTenantStore((s) => s.loadTenantInfo)
  const planLabel = PLAN_LABELS[planNombre] ?? planNombre

  useEffect(() => {
    if (empresaId) loadTenantInfo()
  }, [empresaId, loadTenantInfo])

  if (!empresaNombre) return null

  if (variante === 'card') {
    return (
      <div
        className={`rounded-xl border border-hc-border bg-hc-surface px-3 py-2.5 ${className}`.trim()}
        data-mm="negocio-pertenencia"
      >
        <p className="text-[12px] font-semibold uppercase tracking-wider text-hc-muted">{t('admin.vendedor.tuNegocio')}</p>
        <p className="truncate text-sm font-semibold text-hc-text">{empresaNombre}</p>
        <div className="mt-0.5 flex flex-wrap items-center gap-2">
          {empresaSlug ? (
            <span className="truncate font-mono text-[12px] text-hc-muted">/{empresaSlug}</span>
          ) : null}
          {planNombre ? (
            <span className="rounded-full bg-[var(--hc-info-bg)] px-2 py-0.5 text-[12px] font-semibold text-[var(--hc-link)]">
              {planLabel}
            </span>
          ) : null}
        </div>
      </div>
    )
  }

  return (
    <div
      className={`min-w-0 ${className}`.trim()}
      data-mm="negocio-pertenencia"
      title={empresaSlug ? `${empresaNombre} (/${empresaSlug})` : empresaNombre}
    >
      <p className="truncate text-[12px] font-semibold text-hc-text">{empresaNombre}</p>
      <p className="truncate text-[12px] text-hc-muted">
        {empresaSlug ? `/${empresaSlug}` : t('admin.vendedor.tuNegocio')}
        {planNombre ? ` · ${planLabel}` : ''}
      </p>
    </div>
  )
}
