import { useMemo } from 'react'
import { useTranslation } from 'react-i18next'
import BrandLogo from '@/components/ui/BrandLogo'
import ThemeToggle from '@/components/ui/ThemeToggle'
import useAuthStore from '@/store/authStore'
import { useEncargosPendientesCount } from '@/features/encargos/useEncargos'
import NegocioPertenenciaChip from './NegocioPertenenciaChip'
import PrototipoSidebarNav from './PrototipoSidebarNav'
import { gruposSeller } from './sellerGrupos'
import { useSellerPlan, useSellerRuta } from './SellerPlanContext'
import { useCerrarSesion } from '@/hooks/useCerrarSesion'
import { puedeSegmento } from '@/utils/capacidades'
import { useItemAsesor } from '@/features/asesor/useAsesor'

/**
 * Sidebar desktop PYME / Negocio Plus. Misma descubribilidad base que Emp
 * (POS, Pedidos, Bodegas); extras de plan: Equipo (PYME) / Sucursales (Plus).
 */
export default function SellerSidebar() {
  const plan = useSellerPlan()
  const ruta = useSellerRuta()
  const userName = useAuthStore((s) => s.userName) ?? plan.usuario
  const { t } = useTranslation()
  const cerrarSesionCompleta = useCerrarSesion()
  const { data: pendientesEncargos = 0 } = useEncargosPendientesCount()
  const etiquetaContenido = t('contenido.menu')
  const etiquetaInicio = t('nav.inicio')
  const capacidades = useAuthStore((s) => s.capacidades)
  const asesor = useItemAsesor()
  const grupos = useMemo(
    () => gruposSeller(ruta, plan, pendientesEncargos, etiquetaContenido, (seg) => puedeSegmento(capacidades, seg), etiquetaInicio, asesor),
    [ruta, plan, pendientesEncargos, etiquetaContenido, capacidades, etiquetaInicio, asesor],
  )

  function cerrarSesion() {
    cerrarSesionCompleta()
  }

  return (
    <aside
      className="sticky top-0 hidden h-dvh w-[240px] shrink-0 flex-col border-r border-hc-border bg-hc-surface px-3 py-6 md:flex"
      style={{ backgroundColor: 'var(--hc-surface)' }}
    >
      <div className="mb-3 flex items-center justify-between gap-2 px-2">
        <BrandLogo size={22} wordmarkSize={17} />
        <ThemeToggle className="min-h-11 min-w-11 flex items-center justify-center" />
      </div>
      <span className="mb-5 ml-2 inline-flex w-fit rounded-[5px] bg-[var(--hc-danger-bg)] px-2.5 py-1 text-[10px] font-bold text-hc-primary-text">
        {plan.badge}
      </span>
      <NegocioPertenenciaChip variante="card" className="mb-4" />
      <PrototipoSidebarNav grupos={grupos} ariaLabel="Navegación vendedor" />
      <div className="mt-4 border-t border-hc-border pt-4">
        <div className="flex items-center gap-2 px-1">
          <span className="flex size-8 shrink-0 items-center justify-center rounded-full bg-hc-primary-boton text-xs font-bold text-white">
            {userName.slice(0, 1).toUpperCase()}
          </span>
          <div className="min-w-0 flex-1">
            <p className="truncate text-[13px] font-semibold text-hc-text">{userName}</p>
            <p className="truncate text-[10px] text-hc-muted">{plan.planLabel}</p>
          </div>
          <button
            type="button"
            onClick={cerrarSesion}
            className="shrink-0 rounded-lg px-2 py-1.5 text-[11px] font-semibold text-hc-danger hover:bg-[var(--hc-danger-bg)]"
            aria-label={t('nav.cerrarSesion')}
          >
            Salir
          </button>
        </div>
      </div>
    </aside>
  )
}
