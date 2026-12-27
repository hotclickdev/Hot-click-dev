import {
  BellIcon,
  BuildingStorefrontIcon,
  ClipboardDocumentListIcon,
  Cog6ToothIcon,
  ComputerDesktopIcon,
  CreditCardIcon,
  CubeIcon,
  HomeIcon,
  PhotoIcon,
  QuestionMarkCircleIcon,
  SparklesIcon,
  TruckIcon,
  UserGroupIcon,
} from '@heroicons/react/24/outline'
import { useMemo } from 'react'
import { useTranslation } from 'react-i18next'
import { contenidoActivo } from '@/config/featureFlags'
import BrandLogo from '@/components/ui/BrandLogo'
import ThemeToggle from '@/components/ui/ThemeToggle'
import useAuthStore from '@/store/authStore'
import PrototipoSidebarNav, { type GrupoNav, type ItemNav } from '@/prototipo/compartido/PrototipoSidebarNav'
import NegocioPertenenciaChip from '@/prototipo/compartido/NegocioPertenenciaChip'
import { useEncargosPendientesCount } from '@/features/encargos/useEncargos'
import { RUTA_EMPRENDEDOR } from './constants'
import { usePuedeRutaEmprendedor } from './capacidadEmprendedor'
import { useCerrarSesion } from '@/hooks/useCerrarSesion'
import { useItemAsesor } from '@/features/asesor/useAsesor'

function gruposNav(
  pendientesEncargos: number,
  etiquetaContenido: string,
  etiquetaEquipo: string,
  etiquetaInicio = 'Inicio',
  etiquetaOpciones = 'Opciones',
  asesor: ItemNav | null = null,
): readonly GrupoNav[] {
  return [
  {
    titulo: 'Operar',
    items: [
      { to: RUTA_EMPRENDEDOR, etiqueta: etiquetaInicio, Icono: HomeIcon, end: true },
        { to: `${RUTA_EMPRENDEDOR}/pos`, etiqueta: 'Caja (POS)', Icono: ComputerDesktopIcon, end: true },
      { to: `${RUTA_EMPRENDEDOR}/pedidos`, etiqueta: 'Pedidos', Icono: ClipboardDocumentListIcon },
      { to: `${RUTA_EMPRENDEDOR}/apariencia`, etiqueta: 'Tienda', Icono: BuildingStorefrontIcon, activoEn: [`${RUTA_EMPRENDEDOR}/tienda`] },
      {
        to: `${RUTA_EMPRENDEDOR}/recoleccion`,
        etiqueta: 'HotClick lo lleva',
        Icono: TruckIcon,
      },
      {
        to: `${RUTA_EMPRENDEDOR}/encargos`,
        etiqueta: 'Encargos',
        Icono: ClipboardDocumentListIcon,
        badge: pendientesEncargos,
      },
    ],
  },
  {
    titulo: 'Inventario',
    items: [
      { to: `${RUTA_EMPRENDEDOR}/opciones/bodegas`, etiqueta: 'Mis Bodegas', Icono: BuildingStorefrontIcon },
      { to: `${RUTA_EMPRENDEDOR}/productos`, etiqueta: 'Mis Productos', Icono: CubeIcon },
      ...(contenidoActivo() ? [{ to: `${RUTA_EMPRENDEDOR}/contenido`, etiqueta: etiquetaContenido, Icono: PhotoIcon }] : []),
    ],
  },
  {
    titulo: 'Negocio',
    items: [
      ...(asesor ? [asesor] : []),
      { to: `${RUTA_EMPRENDEDOR}/opciones/cobro`, etiqueta: 'Métodos de Cobro', Icono: CreditCardIcon, end: true },
      { to: `${RUTA_EMPRENDEDOR}/opciones/equipo`, etiqueta: etiquetaEquipo, Icono: UserGroupIcon, end: true },
      { to: `${RUTA_EMPRENDEDOR}/opciones/plan`, etiqueta: 'Tu Plan', Icono: SparklesIcon },
      // Entrada a la pantalla Opciones (Etiquetas, guía y cerrar sesión); las filas repetidas del lateral no se vuelven a listar allí en escritorio.
      { to: `${RUTA_EMPRENDEDOR}/opciones`, etiqueta: etiquetaOpciones, Icono: Cog6ToothIcon, end: true },
    ],
  },
]
}

const CUENTA: readonly ItemNav[] = [
  { to: `${RUTA_EMPRENDEDOR}/opciones/notificaciones`, etiqueta: 'Notificaciones', Icono: BellIcon, end: true },
  { to: `${RUTA_EMPRENDEDOR}/opciones/ayuda`, etiqueta: 'Ayuda y Soporte', Icono: QuestionMarkCircleIcon, end: true },
]

/**
 * Sidebar desktop Emprendimiento. Agrupa Operar / Inventario / Negocio.
 */
export default function EmprendedorSidebar() {
  const userName = useAuthStore((s) => s.userName) ?? 'Emprendedor'
  const { t } = useTranslation()
  const cerrarSesionCompleta = useCerrarSesion()
  const { data: pendientesEncargos = 0 } = useEncargosPendientesCount()
  const etiquetaContenido = t('contenido.menu')
  const etiquetaEquipo = t('admin.vendedor.opciones.filas.equipo')
  const asesor = useItemAsesor()
  const todos = useMemo(
    () => gruposNav(pendientesEncargos, etiquetaContenido, etiquetaEquipo, t('nav.inicio'), t('nav.opciones'), asesor),
    [pendientesEncargos, etiquetaContenido, etiquetaEquipo, t, asesor],
  )
  const puedeRuta = usePuedeRutaEmprendedor()
  const grupos = todos
    .map((g) => ({ ...g, items: g.items.filter((i) => puedeRuta(i.to)) }))
    .filter((g) => g.items.length > 0)

  function cerrarSesion() {
    cerrarSesionCompleta()
  }

  return (
    <aside
      className="sticky top-0 hidden h-dvh w-[240px] shrink-0 flex-col border-r border-hc-border bg-hc-surface px-3 py-6 md:flex"
      style={{ backgroundColor: 'var(--hc-surface)' }}
      data-mm="emp-sidebar"
    >
      <div className="mb-2 flex items-center justify-between gap-2 px-2 pb-5 pt-1">
        <BrandLogo size={20} wordmarkSize={16} />
        <ThemeToggle className="min-h-11 min-w-11 flex items-center justify-center" />
      </div>
      <NegocioPertenenciaChip variante="card" className="mb-4" />
      <PrototipoSidebarNav
        grupos={grupos}
        cuenta={CUENTA}
        ariaLabel="Navegación emprendedor"
      />
      <div className="mt-4 border-t border-hc-border pt-4">
        <div className="flex items-center gap-2 px-1">
          <span className="flex size-8 shrink-0 items-center justify-center rounded-full bg-hc-primary-boton text-xs font-bold text-white">
            {userName.slice(0, 1).toUpperCase()}
          </span>
          <p className="min-w-0 flex-1 truncate text-[13px] font-semibold text-hc-text">{userName}</p>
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
