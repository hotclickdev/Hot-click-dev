import {
  BuildingOffice2Icon,
  BuildingStorefrontIcon,
  ChartBarIcon,
  ClipboardDocumentListIcon,
  Cog6ToothIcon,
  ComputerDesktopIcon,
  CubeIcon,
  PhotoIcon,
  TruckIcon,
  UserGroupIcon,
} from '@heroicons/react/24/outline'
import { useMemo } from 'react'
import { useTranslation } from 'react-i18next'
import { contenidoActivo } from '@/config/featureFlags'
import BrandLogo from '@/components/ui/BrandLogo'
import ThemeToggle from '@/components/ui/ThemeToggle'
import useAuthStore from '@/store/authStore'
import { useEncargosPendientesCount } from '@/features/encargos/useEncargos'
import NegocioPertenenciaChip from './NegocioPertenenciaChip'
import PrototipoSidebarNav, { type GrupoNav, type ItemNav } from './PrototipoSidebarNav'
import { useSellerPlan, useSellerRuta } from './SellerPlanContext'
import type { PlanConfig } from './plan'
import { useCerrarSesion } from '@/hooks/useCerrarSesion'
import { puedeSegmento } from '@/utils/capacidades'

/** Ítem con el segmento de ruta que lo identifica, para filtrarlo por capacidad antes de armar el `to`. */
type ItemSeg = Omit<ItemNav, 'to'> & { seg: string }

function itemPlanExtra(plan: PlanConfig): ItemSeg {
  const esPlus = plan.id === 'negocioPlus'
  return {
    seg: plan.extraOpcion.to,
    etiqueta: esPlus ? 'Sucursales' : 'Equipo',
    Icono: esPlus ? BuildingOffice2Icon : UserGroupIcon,
  }
}

function gruposSeller(
  ruta: (segmento?: string) => string,
  plan: PlanConfig,
  pendientesEncargos: number,
  etiquetaContenido: string,
  puedeSeg: (segmento: string) => boolean = () => true,
): GrupoNav[] {
  const extra = plan.id === 'emprendedor' ? [] : [itemPlanExtra(plan)]
  const grupos: { titulo: string; items: ItemSeg[] }[] = [
    {
      titulo: 'Operar',
      items: [
        { seg: 'pos', etiqueta: 'Caja (POS)', Icono: ComputerDesktopIcon, end: true },
        { seg: 'pedidos', etiqueta: 'Pedidos', Icono: ClipboardDocumentListIcon },
        { seg: 'tienda', etiqueta: 'Tienda', Icono: BuildingStorefrontIcon },
        { seg: 'recoleccion', etiqueta: 'Recolección', Icono: TruckIcon },
        { seg: 'encargos', etiqueta: 'Encargos', Icono: ClipboardDocumentListIcon, badge: pendientesEncargos },
        ...extra,
      ],
    },
    {
      titulo: 'Inventario',
      items: [
        { seg: 'bodegas', etiqueta: 'Mis Bodegas', Icono: BuildingStorefrontIcon },
        { seg: 'productos', etiqueta: 'Mis Productos', Icono: CubeIcon },
        ...(contenidoActivo() ? [{ seg: 'contenido', etiqueta: etiquetaContenido, Icono: PhotoIcon }] : []),
      ],
    },
    {
      titulo: 'Negocio',
      items: [
        { seg: 'reportes', etiqueta: 'Reportes', Icono: ChartBarIcon },
        { seg: 'opciones', etiqueta: 'Opciones', Icono: Cog6ToothIcon },
      ],
    },
  ]
  return grupos
    .map((g) => ({
      titulo: g.titulo,
      items: g.items.filter((i) => puedeSeg(i.seg)).map(({ seg, ...resto }) => ({ ...resto, to: ruta(seg) })),
    }))
    .filter((g) => g.items.length > 0)
}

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
  const capacidades = useAuthStore((s) => s.capacidades)
  const grupos = useMemo(
    () => gruposSeller(ruta, plan, pendientesEncargos, etiquetaContenido, (seg) => puedeSegmento(capacidades, seg)),
    [ruta, plan, pendientesEncargos, etiquetaContenido, capacidades],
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
      <span className="mb-5 ml-2 inline-flex w-fit rounded-[5px] bg-[var(--hc-danger-bg)] px-2.5 py-1 text-[10px] font-bold text-hc-primary">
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
            aria-label="Cerrar sesión"
          >
            Salir
          </button>
        </div>
      </div>
    </aside>
  )
}
