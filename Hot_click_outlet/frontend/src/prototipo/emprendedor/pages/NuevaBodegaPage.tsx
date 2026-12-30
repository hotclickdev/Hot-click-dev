import EmprendedorPageFrame from '../ui/EmprendedorPageFrame'
import { RUTA_EMPRENDEDOR } from '../constants'
import { NuevaBodegaPage as AltaBodega } from '@/prototipo/compartido/NuevaBodegaPage'
import { useTranslation } from 'react-i18next'
import { useLocation } from 'react-router-dom'
import { rutaVolver } from '@/pages/plataforma/tiendaRapida'

const RUTA_BODEGAS = `${RUTA_EMPRENDEDOR}/opciones/bodegas`

/**
 * Wrapper Emprendedor del alta de bodega compartida.
 */
export default function NuevaBodegaPage() {
  const { t } = useTranslation()
  const volver = rutaVolver(useLocation().search)
  return (
    <EmprendedorPageFrame titulo={t('admin.vendedor.bodega.nuevaTitulo')} volverA={RUTA_BODEGAS}>
      <AltaBodega volverA={RUTA_BODEGAS} rutaExito={volver ?? RUTA_BODEGAS} soloFormulario />
    </EmprendedorPageFrame>
  )
}
