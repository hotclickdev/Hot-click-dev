import iconProductos from './assets/icon-productos.svg?raw'
import iconTienda from './assets/icon-tienda.svg?raw'
import iconOpciones from './assets/icon-opciones.svg?raw'
import { useLocation } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { RUTA_EMPRENDEDOR } from './constants'
import { usePuedeRutaEmprendedor } from './capacidadEmprendedor'
import BottomNavPrimitivo, { type ItemBottomNavPrimitivo } from '@/components/layout/BottomNavPrimitivo'
import { IconoSvgTab, IconoMenuTab, IconoReportesTab } from '../compartido/bottomNavIconos'

/**
 * Bottom nav Emprendedor — Menú Principal al centro.
 */
export default function EmprendedorBottomNav() {
  const { pathname } = useLocation()
  const puedeRuta = usePuedeRutaEmprendedor()
  const { t } = useTranslation()

  const items: ItemBottomNavPrimitivo[] = [
    {
      key: 'productos',
      to: `${RUTA_EMPRENDEDOR}/productos`,
      label: t('admin.vendedor.barra.productos'),
      renderIcon: ({ active }) => <IconoSvgTab svg={iconProductos} active={active} />,
    },
    {
      key: 'tienda',
      // Dueño: pantalla «Tienda» (datos, apariencia, perfil). Quien solo ve la tienda (visibilidad) va a la vista de la tienda.
      to: puedeRuta(`${RUTA_EMPRENDEDOR}/apariencia`) ? `${RUTA_EMPRENDEDOR}/apariencia` : `${RUTA_EMPRENDEDOR}/tienda`,
      label: t('admin.vendedor.barra.tienda'),
      renderIcon: ({ active }) => <IconoSvgTab svg={iconTienda} active={active} />,
    },
    {
      key: 'menu',
      to: RUTA_EMPRENDEDOR,
      label: t('admin.vendedor.barra.menu'),
      end: true,
      renderIcon: ({ active }) => <IconoMenuTab active={active} />,
    },
    {
      key: 'reportes',
      to: `${RUTA_EMPRENDEDOR}/reportes`,
      label: t('admin.vendedor.barra.reportes'),
      renderIcon: ({ active }) => <IconoReportesTab active={active} />,
    },
    {
      key: 'opciones',
      to: `${RUTA_EMPRENDEDOR}/opciones`,
      label: t('admin.vendedor.barra.opciones'),
      renderIcon: ({ active }) => <IconoSvgTab svg={iconOpciones} active={active} />,
    },
  ]

  return <BottomNavPrimitivo className="hc-barra-panel" items={items.filter((i) => puedeRuta(i.to))} pathname={pathname} ariaLabel="Navegación emprendedor" />
}
