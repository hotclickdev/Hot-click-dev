import { useTranslation } from 'react-i18next'
import CategoryTile from '@/components/comprador/CategoryTile'
import { RUTA_CATEGORIAS } from '@/components/comprador/header/useHeaderComprador'
import { useCategoriasCatalogo } from '@/components/comprador/useCategoriasCatalogo'
import EncabezadoSeccion from '../compra/EncabezadoSeccion'
import { MAX_CATEGORIAS_HOME } from '../homeCompraHelpers'
import { rutaCategoriaInicio } from './destinosInicio'

const GRILLA = 'grid grid-cols-2 gap-x-3 gap-y-[18px] sm:grid-cols-3 lg:grid-cols-6 lg:gap-x-4'

export default function CategoriasInicio() {
  const { t } = useTranslation()
  const { categorias, cargando } = useCategoriasCatalogo()
  if (!cargando && categorias.length === 0) return null
  return (
    <section aria-labelledby="home-categorias" className="flex flex-col gap-3 lg:gap-4">
      <EncabezadoSeccion
        id="home-categorias"
        titulo={t('home.compra.categorias')}
        accion={{ texto: t('home.compra.todas'), textoDesktop: t('home.compra.todasDesktop'), to: RUTA_CATEGORIAS }}
      />
      {cargando ? (
        <ul aria-hidden="true" className={GRILLA}>
          {Array.from({ length: MAX_CATEGORIAS_HOME }, (_, n) => <li key={n}><div className="hc-skeleton h-[153px] rounded-[14px]" /></li>)}
        </ul>
      ) : (
        <ul className={GRILLA}>
          {categorias.slice(0, MAX_CATEGORIAS_HOME).map((c) => (
            <li key={c.id} className="min-w-0"><CategoryTile nombre={c.nombre} cantidad={c.cantidad} fotoUrl={c.fotoUrl} to={rutaCategoriaInicio(c.slug)} /></li>
          ))}
        </ul>
      )}
    </section>
  )
}
