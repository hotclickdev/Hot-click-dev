import { useTranslation } from 'react-i18next'
import BodegasListaVista from '@/prototipo/compartido/BodegasListaVista'
import EnlacePrimario from '../ui/EnlacePrimario'
import EmprendedorPageFrame from '../ui/EmprendedorPageFrame'
import { RUTA_EMPRENDEDOR } from '../constants'
import { useBodegasEmprendedor } from '../hooks/useBodegasEmprendedor'

const RUTA_NUEVA_BODEGA = `${RUTA_EMPRENDEDOR}/opciones/bodegas/nueva`

/**
 * Mis bodegas (Figma 78:128 / 352:9400) — chrome Emp + vista compartida.
 */
export default function BodegasPage() {
  const { bodegas, cargando, error } = useBodegasEmprendedor()
  const { t } = useTranslation()

  return (
    <EmprendedorPageFrame
      titulo={t('admin.vendedor.bodegas.titulo')}
      volverA={`${RUTA_EMPRENDEDOR}/opciones`}
      subtitulo={t('admin.vendedor.bodegas.subtitulo')}
    >
      <BodegasListaVista
        bodegas={bodegas}
        cargando={cargando}
        error={error}
        rutaNueva={RUTA_NUEVA_BODEGA}
        variante="emp"
        ctaNueva={<EnlacePrimario to={RUTA_NUEVA_BODEGA}>{t('admin.vendedor.bodegas.nueva')}</EnlacePrimario>}
      />
    </EmprendedorPageFrame>
  )
}
