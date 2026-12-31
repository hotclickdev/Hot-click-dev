import {
  BanknotesIcon,
  BuildingOffice2Icon,
  BuildingStorefrontIcon,
  ChartBarIcon,
  ClipboardDocumentListIcon,
  Cog6ToothIcon,
  ComputerDesktopIcon,
  CubeIcon,
  HomeIcon,
  PhotoIcon,
  TruckIcon,
  UserGroupIcon,
} from '@heroicons/react/24/outline'
import { contenidoActivo } from '@/config/featureFlags'
import type { GrupoNav, ItemNav } from './PrototipoSidebarNav'
import { extrasPlan, type PlanConfig } from './plan'

/** Ítem con el segmento de ruta que lo identifica, para filtrarlo por capacidad antes de armar el `to`. */
type ItemSeg = Omit<ItemNav, 'to'> & { seg: string }

function itemsPlanExtra(plan: PlanConfig): ItemSeg[] {
  return extrasPlan(plan).map((e) => e.to === 'sucursales'
    ? { seg: e.to, etiqueta: 'Sucursales', Icono: BuildingOffice2Icon }
    : { seg: e.to, etiqueta: 'Equipo', Icono: UserGroupIcon })
}

export function gruposSeller(
  ruta: (segmento?: string) => string,
  plan: PlanConfig,
  pendientesEncargos: number,
  etiquetaContenido: string,
  puedeSeg: (segmento: string) => boolean = () => true,
  etiquetaInicio = 'Inicio',
  asesor: ItemNav | null = null,
): GrupoNav[] {
  const extra = itemsPlanExtra(plan)
  const grupos: { titulo: string; items: ItemSeg[] }[] = [
    {
      titulo: 'Operar',
      items: [
        { seg: '', etiqueta: etiquetaInicio, Icono: HomeIcon, end: true },
        { seg: 'pos', etiqueta: 'Caja (POS)', Icono: ComputerDesktopIcon, end: true },
        { seg: 'pedidos', etiqueta: 'Pedidos', Icono: ClipboardDocumentListIcon },
        { seg: 'tienda', etiqueta: 'Tienda', Icono: BuildingStorefrontIcon },
        { seg: 'recoleccion', etiqueta: 'HotClick lo lleva', Icono: TruckIcon },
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
        { seg: 'dinero-y-plan', etiqueta: 'Mi dinero y plan', Icono: BanknotesIcon },
        { seg: 'opciones', etiqueta: 'Opciones', Icono: Cog6ToothIcon },
      ],
    },
  ]
  return grupos
    .map((g) => ({
      titulo: g.titulo,
      // «Asesor» va primero en Negocio, encima de Reportes; `null` con el interruptor apagado o si no es el dueño.
      items: [...(asesor && g.titulo === 'Negocio' ? [asesor] : []), ...g.items.filter((i) => puedeSeg(i.seg)).map(({ seg, ...resto }) => (
        // «Tienda» abre la pantalla unificada (datos, apariencia y perfil; solo si puede, es del dueño) y sigue activo en /tienda.
        seg === 'tienda' && puedeSeg('apariencia')
          ? { ...resto, to: ruta('apariencia'), activoEn: [ruta('tienda')] }
          : { ...resto, to: ruta(seg) }
      ))],
    }))
    .filter((g) => g.items.length > 0)
}
