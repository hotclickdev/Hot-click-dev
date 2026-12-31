import { useTranslation } from 'react-i18next'
import { Link } from 'react-router-dom'
import useRutaPanel from '@/app/useRutaPanel'
import { usePuede } from '@/utils/capacidades'
import { esPrefijoVendedor } from '@/utils/planPaths'
import { AdminFilterChip } from '@/prototipo/admin/AdminUi'
import { ProductGrid } from './productSearch/ProductGrid'
import { usePOSProductSearch } from './productSearch/usePOSProductSearch'
import type { ProductoPos } from './productSearch/posProductSearchHelpers'

export default function POSProductSearch({
  onAdd,
  cantidades = {},
}: {
  onAdd: (p: ProductoPos) => void
  cantidades?: Record<string, number>
}) {
  const { t } = useTranslation()
  const rutaPanel = useRutaPanel()
  const puedeProductos = usePuede('productos')
  // Solo ADMIN y paneles de plan tienen `productos/nuevo`: la caja no (gerente/cajero ven la caja, no el panel).
  const rutaNuevoValida = rutaPanel === '/admin' || esPrefijoVendedor(rutaPanel)
  const {
    categorias,
    catSel,
    productos,
    loadingCat,
    loadingProd,
    query,
    searchResults,
    searchLoading,
    avisoLectura,
    cerrarAvisoLectura,
    inputRef,
    cargarPorCategoria,
    cargarTodos,
    handleChange,
    handleKeyDown,
    handleAdd,
  } = usePOSProductSearch(onAdd)

  const items = query ? searchResults : productos
  const vacioBusqueda = Boolean(query) && searchResults.length === 0 && !searchLoading

  return (
    <div className="flex h-full flex-col gap-3">
      <div className="relative">
        <input
          ref={inputRef}
          type="text"
          data-pos-search
          data-mm="pos-buscar"
          value={query}
          onChange={handleChange}
          onKeyDown={handleKeyDown}
          placeholder={t('pos.venta.buscarPlaceholder')}
          aria-label={t('pos.venta.buscarPlaceholder')}
          className="w-full rounded-xl border border-hc-border bg-hc-surface-2 px-3.5 py-3 text-[13px] text-hc-text outline-none placeholder:text-hc-muted"
        />
        {(searchLoading || loadingProd) && (
          <div
            role="status"
            aria-label={t('pos.pago.cargando')}
            className="absolute right-3 top-1/2 h-4 w-4 -translate-y-1/2 animate-spin rounded-full border-2"
            style={{ borderColor: 'var(--hc-primary)', borderTopColor: 'transparent' }}
          />
        )}
      </div>

      {avisoLectura && (
        <div
          role="alert"
          data-testid="pos-aviso-lectura"
          className="flex items-center justify-between gap-3 rounded-xl bg-hc-warning-bg px-3.5 py-2 text-[13px] text-hc-warning"
        >
          <span className="min-w-0 break-words">
            {t(`pos.venta.lectura.${avisoLectura.tipo}`, { texto: avisoLectura.texto })}
          </span>
          <button type="button" onClick={cerrarAvisoLectura} className="min-h-11 shrink-0 font-semibold underline">
            {t('pos.venta.lectura.cerrar')}
          </button>
        </div>
      )}

      {!query && (
        <div className="-mx-1 flex gap-2 overflow-x-auto px-1">
          <AdminFilterChip activo={!catSel} onClick={() => cargarTodos(categorias)}>
            {t('pos.venta.todasCategorias')}
          </AdminFilterChip>
          {categorias.map((cat) => (
            <AdminFilterChip
              key={String(cat.id)}
              activo={catSel?.id === cat.id}
              onClick={() => cargarPorCategoria(cat)}
            >
              {cat.nombreCategoria ?? t('pos.venta.categoriaSinNombre')}
            </AdminFilterChip>
          ))}
        </div>
      )}

      <div className="flex-1 overflow-y-auto">
        {vacioBusqueda ? (
          <p className="py-10 text-center text-sm text-hc-muted">Sin resultados para “{query}”</p>
        ) : loadingCat ? (
          <div className="flex justify-center py-8">
            <div
              className="h-6 w-6 animate-spin rounded-full border-2"
              style={{ borderColor: 'var(--hc-primary)', borderTopColor: 'transparent' }}
            />
          </div>
        ) : categorias.length === 0 && !query ? (
          <div className="flex flex-col items-center gap-3 py-10 text-center">
            <p className="text-sm text-hc-muted">
              Este negocio aún no tiene productos para vender en caja
            </p>
            {puedeProductos && rutaNuevoValida && (
              <Link
                to={`${rutaPanel}/productos/nuevo`}
                className="inline-flex min-h-11 w-full max-w-xs items-center justify-center rounded-[14px] bg-hc-primary-boton px-5 py-3 text-sm font-bold text-white hover:bg-hc-primary-boton-hover active:bg-hc-primary-boton-press"
              >
                {t('pos.venta.primerProducto')}
              </Link>
            )}
          </div>
        ) : (
          <ProductGrid items={items} cantidades={cantidades} onAdd={handleAdd} />
        )}
      </div>
    </div>
  )
}
