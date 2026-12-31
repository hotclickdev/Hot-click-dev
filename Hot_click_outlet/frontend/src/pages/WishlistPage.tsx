import { useNavigate } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import useWishlistStore from '@/store/wishlistStore'
import ProductCard from '@/components/comprador/ProductCard'
import IconoFigma from '@/components/comprador/IconoFigma'
import { ICONOS_COMPRADOR } from '@/components/comprador/iconosComprador'
import EstadoVacio from '@/components/comprador/estados/EstadoVacio'
import { IconoCorazon } from '@/components/comprador/estados/iconosEstado'
import type { Producto } from '@/types/producto'
import { FONDO_BLANCO_VACIO } from './perfil/cuenta/cuentaEstilos'
import CuentaShell from './perfil/cuenta/CuentaShell'

/** Favoritos: Figma `30:1224` (con productos) y `45:1799` (vacío). Usa la `ProductCard` compartida. */
export default function WishlistPage() {
  const { t } = useTranslation()
  const navigate = useNavigate()
  const items = useWishlistStore((s) => s.items)
  const cantidad = t('favoritos.guardados', { count: items.length })

  if (items.length === 0) {
    return (
      <CuentaShell seccion="favoritos" titulo={t('favoritos.titulo')} movil={{ atras: '/perfil', barraInferior: true }}>
        <div className={FONDO_BLANCO_VACIO}>
          <EstadoVacio
            nivel="h2"
            tono="rojo"
            espaciado="cuenta"
            icono={<IconoCorazon />}
            titulo={t('favoritos.vacioTitulo')}
            texto={t('favoritos.vacioTexto')}
            accion={{ texto: t('favoritos.explorar'), onClick: () => navigate('/categorias') }}
          >
            <p className="flex items-center gap-[10px] rounded-[12px] bg-hc-blue-50 px-[14px] py-3 text-left text-[13px] leading-[18px] text-hc-blue-600">
              <IconoFigma src={ICONOS_COMPRADOR.consultaDestello} size={18} className="shrink-0" />
              <span className="min-w-0 flex-1">{t('favoritos.consejo')}</span>
            </p>
          </EstadoVacio>
        </div>
      </CuentaShell>
    )
  }

  return (
    <CuentaShell
      seccion="favoritos"
      titulo={t('favoritos.titulo')}
      movil={{
        atras: '/perfil',
        barraInferior: true,
        acciones: <span className="shrink-0 text-[13px] leading-[normal] text-hc-n-600">{cantidad}</span>,
      }}
    >
      <div className="px-4 pb-5 pt-[14px] lg:p-0">
        <p className="mb-4 hidden text-[13px] text-hc-n-600 lg:block">{cantidad}</p>
        <ul className="grid grid-cols-[repeat(auto-fill,167px)] justify-between gap-y-4 lg:justify-start lg:gap-x-4">
          {items.map((item) => (
            <li key={item.id}>
              <ProductCard product={item as unknown as Producto} className="w-[167px]" />
            </li>
          ))}
        </ul>
      </div>
    </CuentaShell>
  )
}
