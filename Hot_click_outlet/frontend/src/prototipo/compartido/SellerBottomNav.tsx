import { useLocation } from 'react-router-dom'
import { useSellerRuta } from './SellerPlanContext'
import iconProductos from './assets/icon-productos.svg?raw'
import iconTienda from './assets/icon-tienda.svg?raw'
import iconOpciones from './assets/icon-opciones.svg?raw'
import BottomNavPrimitivo, { type ItemBottomNavPrimitivo } from '@/components/layout/BottomNavPrimitivo'
import { IconoSvgTab, IconoMenuTab, IconoReportesTab } from './bottomNavIconos'
import { usePuedeSegmento } from '@/utils/capacidades'

/**
 * Bottom nav PYME / Negocio Plus — Menú Principal al centro.
 */
export default function SellerBottomNav() {
  const ruta = useSellerRuta()
  const { pathname } = useLocation()
  const puedeSeg = usePuedeSegmento()

  const todos: ItemBottomNavPrimitivo[] = [
    {
      key: 'productos',
      to: ruta('productos'),
      label: 'Productos',
      renderIcon: ({ active }) => <IconoSvgTab svg={iconProductos} active={active} />,
    },
    {
      key: 'tienda',
      // Dueño: pantalla «Tienda» (datos, apariencia, perfil). Quien solo ve la tienda (visibilidad) va a la vista de la tienda.
      to: puedeSeg('apariencia') ? ruta('apariencia') : ruta('tienda'),
      label: 'Tienda',
      renderIcon: ({ active }) => <IconoSvgTab svg={iconTienda} active={active} />,
    },
    {
      key: 'menu',
      to: ruta(''),
      label: 'Menú Principal',
      end: true,
      renderIcon: ({ active }) => <IconoMenuTab active={active} />,
    },
    {
      key: 'reportes',
      to: ruta('reportes'),
      label: 'Reportes',
      renderIcon: ({ active }) => <IconoReportesTab active={active} />,
    },
    {
      key: 'opciones',
      to: ruta('opciones'),
      label: 'Opciones',
      renderIcon: ({ active }) => <IconoSvgTab svg={iconOpciones} active={active} />,
    },
  ]
  // Empleado: sin Tienda (visibilidad) ni Reportes con costos; las claves coinciden con el segmento de ruta.
  const items = todos.filter((i) => i.key === 'menu' || puedeSeg(i.key))

  return <BottomNavPrimitivo className="hc-barra-panel" items={items} pathname={pathname} ariaLabel="Navegación del vendedor" />
}
