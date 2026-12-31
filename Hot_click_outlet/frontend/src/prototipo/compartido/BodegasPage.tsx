import { useTranslation } from 'react-i18next'
import { EncabezadoPagina } from './ui'
import { useSellerRuta } from './SellerPlanContext'
import { useBodegasEmprendedor } from '@/prototipo/emprendedor/hooks/useBodegasEmprendedor'
import EntradaPagina from './motion/EntradaPagina'
import BodegasListaVista from './BodegasListaVista'

/**
 * Mis bodegas (Figma 78:303) — chrome Seller + vista compartida.
 */
export default function BodegasPage() {
  const ruta = useSellerRuta()
  const { bodegas, cargando, error } = useBodegasEmprendedor()
  const rutaNueva = ruta('bodegas/nueva')
  const { t } = useTranslation()

  return (
    <EntradaPagina>
      <main className="px-5 pb-8 pt-[60px]">
        <EncabezadoPagina titulo={t('admin.vendedor.bodegas.titulo')} subtitulo={t('admin.vendedor.bodegas.subtitulo')} volverA={ruta('opciones')} />
        <BodegasListaVista
          bodegas={bodegas}
          cargando={cargando}
          error={error}
          rutaNueva={rutaNueva}
          variante="seller"
        />
      </main>
    </EntradaPagina>
  )
}
