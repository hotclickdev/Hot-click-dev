import { Link } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import IconoFigma from '@/components/comprador/IconoFigma'
import { ICONOS_COMPRADOR } from '@/components/comprador/iconosComprador'
import { RUTA_BUSCAR_FOTO } from '@/pages/buscar/rutasBuscar'
import useChatStore from '@/store/chatStore'

const TILE = 'hc-press flex min-h-[64px] w-full flex-col items-center justify-center gap-1 rounded-[14px] border border-hc-n-200 bg-hc-n-0 px-1 py-2 text-center text-[12px] font-semibold leading-[15px] text-hc-n-900 lg:min-h-11 lg:flex-row lg:gap-2 lg:px-4 lg:text-[13px]'

/**
 * Cuatro atajos fijos del inicio (con `VITE_FF_ENCONTRAR_V3`): búsqueda por foto, asistente, favoritos y «Descubrí».
 * Antes estaban enterrados (la cámara solo dentro del panel de búsqueda; favoritos, dos toques dentro de Cuenta).
 */
export default function AtajosEncontrar() {
  const { t } = useTranslation()
  const abrirChat = useChatStore((s) => s.open)
  return (
    <nav aria-label={t('encontrarV3.atajos.aria')}>
      <ul className="grid grid-cols-4 gap-2 lg:flex lg:gap-3">
        <li className="lg:shrink-0">
          <Link to={RUTA_BUSCAR_FOTO} className={TILE}>
            <IconoFigma src={ICONOS_COMPRADOR.buscarFoto} size={22} className="text-hc-blue-600" />
            <span>{t('encontrarV3.atajos.foto')}</span>
          </Link>
        </li>
        {/* En PC el asistente ya tiene su botón con texto en el encabezado: aquí no se repite. */}
        <li className="lg:hidden">
          <button type="button" onClick={() => abrirChat()} className={TILE}>
            <IconoFigma src={ICONOS_COMPRADOR.asistente} size={22} className="text-hc-blue-600" />
            <span>{t('encontrarV3.atajos.asistente')}</span>
          </button>
        </li>
        <li className="lg:shrink-0">
          <Link to="/wishlist" className={TILE}>
            <IconoFigma src={ICONOS_COMPRADOR.headerFavoritos} size={22} className="text-hc-red-600" />
            <span>{t('encontrarV3.atajos.favoritos')}</span>
          </Link>
        </li>
        <li className="lg:shrink-0">
          <Link to="/descubri" className={TILE}>
            <IconoFigma src={ICONOS_COMPRADOR.consultaDestello} size={22} className="text-hc-blue-600" />
            <span>{t('encontrarV3.atajos.descubri')}</span>
          </Link>
        </li>
      </ul>
    </nav>
  )
}
