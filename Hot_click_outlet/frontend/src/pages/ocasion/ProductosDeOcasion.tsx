import { useTranslation } from 'react-i18next'
import ProductCard from '@/components/comprador/ProductCard'
import { RetryBanner } from '@/components/ui/RetryBanner'
import { CLASE_GRILLA_TARJETAS } from '@/pages/catalogo/catalogoGrilla'
import EncabezadoSeccion from '@/pages/home/compra/EncabezadoSeccion'
import type { OcasionProducto } from '@/services/ocasionService'
import { productoParaTarjeta } from './ocasionHelpers'

type Props = {
  productos: OcasionProducto[]
  pagina: number
  paginas: number
  cargando: boolean
  error: boolean
  onReintentar: () => void
  onPagina: (n: number) => void
}

const BOTON_PAGINA = 'min-h-11 min-w-[44px] rounded-full border border-hc-n-200 bg-hc-n-0 px-4 text-[13px] font-semibold text-hc-n-900 disabled:cursor-not-allowed disabled:opacity-50'

/** Productos de la ocasión con la tarjeta del catálogo y paginación simple (la página vive en la URL). */
export default function ProductosDeOcasion({ productos, pagina, paginas, cargando, error, onReintentar, onPagina }: Props) {
  const { t } = useTranslation()
  return (
    <section aria-labelledby="productos-ocasion" className="flex flex-col gap-3 lg:gap-4">
      <EncabezadoSeccion id="productos-ocasion" titulo={t('ocasionPagina.productosTitulo')} />
      {error ? (
        <RetryBanner message={t('ocasionPagina.errorProductos')} onRetry={onReintentar} />
      ) : cargando ? (
        <div role="status" className={CLASE_GRILLA_TARJETAS}>
          <span className="sr-only">{t('common.loading')}</span>
          {Array.from({ length: 6 }, (_, i) => <div key={i} className="h-[280px] w-[167px] animate-pulse rounded-[14px] bg-hc-n-100" />)}
        </div>
      ) : (
        <>
          <div className={CLASE_GRILLA_TARJETAS}>
            {productos.map((p, i) => <ProductCard key={p.id} product={productoParaTarjeta(p)} className="w-[167px]" priority={i < 4} />)}
          </div>
          {paginas > 1 && (
            <nav aria-label={t('ocasionPagina.paginacion')} className="flex items-center justify-center gap-3 pt-2">
              <button type="button" className={BOTON_PAGINA} disabled={pagina <= 0} onClick={() => onPagina(pagina - 1)}>{t('ocasionPagina.anterior')}</button>
              <p role="status" className="text-[13px] text-hc-n-600">{t('ocasionPagina.paginaDe', { pagina: pagina + 1, total: paginas })}</p>
              <button type="button" className={BOTON_PAGINA} disabled={pagina + 1 >= paginas} onClick={() => onPagina(pagina + 1)}>{t('ocasionPagina.siguiente')}</button>
            </nav>
          )}
        </>
      )}
    </section>
  )
}
