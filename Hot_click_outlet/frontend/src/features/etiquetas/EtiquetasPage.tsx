import { useId, useMemo, useState } from 'react'
import { createPortal } from 'react-dom'
import { useQuery } from '@tanstack/react-query'
import { useTranslation } from 'react-i18next'
import useAuthStore from '@/store/authStore'
import { formatPrice } from '@/utils/format'
import CantidadEtiquetas from './CantidadEtiquetas'
import EtiquetaProducto from './EtiquetaProducto'
import { cargarEtiquetables } from './etiquetasApi'
import {
  MAX_ETIQUETAS,
  TAMANOS_ETIQUETA,
  codigoDeProducto,
  codigoLegible,
  cssImpresion,
  expandirEtiquetas,
  filtrarPorTexto,
  paginarEtiquetas,
} from './etiquetasHelpers'

/**
 * Etiquetas de producto (VITE_FF_ETIQUETAS): elegir productos y cantidades, tamaño común, vista previa e impresión
 * o PDF desde el diálogo del navegador. El código Code 128 se dibuja aquí a partir del barcode o del SKU; no hay backend nuevo.
 */
export default function EtiquetasPage() {
  const { t } = useTranslation()
  const empresaId = useAuthStore((s) => s.empresaId)
  const idTamano = useId()
  const idBuscar = useId()
  const [tamanoId, setTamanoId] = useState<string>(TAMANOS_ETIQUETA[0].id)
  const [texto, setTexto] = useState('')
  const [cantidades, setCantidades] = useState<Record<string, number>>({})

  const { data, isLoading, isError, refetch } = useQuery({
    queryKey: ['etiquetas', 'productos', empresaId],
    queryFn: cargarEtiquetables,
  })
  const productos = useMemo(() => data ?? [], [data])
  const visibles = useMemo(() => filtrarPorTexto(productos, texto), [productos, texto])
  const tamano = TAMANOS_ETIQUETA.find((x) => x.id === tamanoId) ?? TAMANOS_ETIQUETA[0]
  const { etiquetas, recortado } = useMemo(() => expandirEtiquetas(productos, cantidades), [productos, cantidades])
  const paginas = useMemo(() => paginarEtiquetas(etiquetas, tamano), [etiquetas, tamano])

  function alternar(id: string, marcado: boolean) {
    setCantidades((prev) => {
      const sig = { ...prev }
      if (marcado) sig[id] = prev[id] || 1
      else delete sig[id]
      return sig
    })
  }

  function seleccionarTodos() {
    setCantidades((prev) => {
      const sig = { ...prev }
      for (const p of visibles) if (codigoDeProducto(p)) sig[p.id] = prev[p.id] || 1
      return sig
    })
  }

  return (
    <main className="px-5 py-8 md:px-12 md:py-12">
      <style>{cssImpresion(tamano)}</style>
      <div className="md:max-w-[960px]">
        <h1 className="font-display text-[22px] font-bold text-hc-text md:text-[28px]">{t('admin.vendedor.etiquetas.titulo')}</h1>
        <p className="mt-0.5 text-xs text-hc-muted md:text-sm">{t('admin.vendedor.etiquetas.subtitulo')}</p>

        <div className="mt-6 flex flex-col gap-4 md:flex-row md:items-end">
          <div className="flex flex-col gap-1.5 md:w-[320px]">
            <label htmlFor={idTamano} className="text-sm font-medium text-hc-text">{t('admin.vendedor.etiquetas.tamano')}</label>
            <select
              id={idTamano}
              value={tamanoId}
              onChange={(e) => setTamanoId(e.target.value)}
              className="min-h-11 rounded-[10px] border border-hc-border bg-hc-surface px-3 text-sm text-hc-text"
            >
              {TAMANOS_ETIQUETA.map((x) => (
                <option key={x.id} value={x.id}>{t(`admin.vendedor.etiquetas.tamanos.${x.id}`)}</option>
              ))}
            </select>
          </div>
          <div className="flex flex-1 flex-col gap-1.5">
            <label htmlFor={idBuscar} className="text-sm font-medium text-hc-text">{t('admin.vendedor.etiquetas.buscar')}</label>
            <input
              id={idBuscar}
              type="search"
              value={texto}
              onChange={(e) => setTexto(e.target.value)}
              placeholder={t('admin.vendedor.etiquetas.buscarPlaceholder')}
              className="min-h-11 rounded-[10px] border border-hc-border bg-hc-surface px-3 text-sm text-hc-text"
            />
          </div>
        </div>

        <div className="mt-4 flex flex-wrap gap-2">
          <button type="button" onClick={seleccionarTodos} className="min-h-11 rounded-[10px] border border-hc-border px-4 text-sm font-medium text-hc-text">
            {t('admin.vendedor.etiquetas.seleccionarTodos')}
          </button>
          <button type="button" onClick={() => setCantidades({})} className="min-h-11 rounded-[10px] border border-hc-border px-4 text-sm font-medium text-hc-text">
            {t('admin.vendedor.etiquetas.quitarSeleccion')}
          </button>
        </div>

        <div className="mt-4">
          {isLoading && <p role="status" className="text-sm text-hc-muted">{t('admin.vendedor.etiquetas.cargando')}</p>}
          {isError && (
            <div role="alert" className="flex flex-wrap items-center gap-3 text-sm text-hc-primary">
              <span>{t('admin.vendedor.etiquetas.error')}</span>
              <button type="button" onClick={() => void refetch()} className="min-h-11 rounded-[10px] border border-hc-border px-4 font-medium text-hc-text">
                {t('admin.vendedor.etiquetas.reintentar')}
              </button>
            </div>
          )}
          {!isLoading && !isError && productos.length === 0 && <p className="text-sm text-hc-muted">{t('admin.vendedor.etiquetas.vacio')}</p>}
          {!isLoading && !isError && productos.length > 0 && visibles.length === 0 && (
            <p className="text-sm text-hc-muted">{t('admin.vendedor.etiquetas.sinResultados')}</p>
          )}
        </div>

        <ul className="mt-2 divide-y divide-hc-border" data-testid="etiquetas-lista">
          {visibles.map((p) => {
            const codigo = codigoDeProducto(p)
            const cantidad = cantidades[p.id]
            return (
              <li key={p.id} className="flex flex-wrap items-center gap-3 py-3">
                <input
                  type="checkbox"
                  className="size-5 shrink-0"
                  checked={cantidad !== undefined}
                  disabled={!codigo}
                  aria-label={t('admin.vendedor.etiquetas.seleccionar', { nombre: p.nombre })}
                  onChange={(e) => alternar(p.id, e.target.checked)}
                />
                <div className="min-w-0 flex-1">
                  <p className="truncate text-sm font-medium text-hc-text">{p.nombre}</p>
                  <p className="break-words text-xs text-hc-muted">
                    {p.precio !== null && `${formatPrice(p.precio)} · `}
                    {codigo
                      ? `${t(codigo.origen === 'sku' ? 'admin.vendedor.etiquetas.usaSku' : 'admin.vendedor.etiquetas.usaBarcode')}: ${codigo.valor}`
                      : t('admin.vendedor.etiquetas.sinCodigo')}
                  </p>
                  {codigo && !codigoLegible(codigo.valor, tamano) && (
                    <p className="mt-0.5 text-xs text-hc-primary">{t('admin.vendedor.etiquetas.codigoLargo')}</p>
                  )}
                </div>
                <CantidadEtiquetas
                  cantidad={cantidad}
                  etiquetaAria={t('admin.vendedor.etiquetas.cantidad', { nombre: p.nombre })}
                  onCambio={(n) => setCantidades((prev) => ({ ...prev, [p.id]: n }))}
                />
              </li>
            )
          })}
        </ul>

        <section className="mt-8" aria-labelledby={`${idBuscar}-prev`}>
          <h2 id={`${idBuscar}-prev`} className="font-display text-lg font-bold text-hc-text">{t('admin.vendedor.etiquetas.vistaPrevia')}</h2>
          <p role="status" className="mt-1 text-sm text-hc-muted" data-testid="etiquetas-total">{t('admin.vendedor.etiquetas.total', { count: etiquetas.length })}</p>
          {recortado && <p role="status" className="mt-1 text-sm text-hc-primary">{t('admin.vendedor.etiquetas.tope', { max: MAX_ETIQUETAS })}</p>}
          <div className="mt-3 flex flex-wrap items-center gap-3">
            <button
              type="button"
              disabled={etiquetas.length === 0}
              onClick={() => window.print()}
              className="min-h-11 rounded-[10px] bg-hc-primary-boton px-5 text-sm font-semibold text-white disabled:opacity-40"
            >
              {t('admin.vendedor.etiquetas.imprimir')}
            </button>
            <p className="text-xs text-hc-muted md:max-w-[520px]">{t('admin.vendedor.etiquetas.ayudaImprimir')}</p>
          </div>
          {etiquetas.length === 0 && <p className="mt-4 text-sm text-hc-muted">{t('admin.vendedor.etiquetas.sinSeleccion')}</p>}
        </section>
      </div>

      {etiquetas.length > 0 && (
        <div
          className="mt-4 flex flex-wrap gap-2 overflow-x-auto rounded-[10px] bg-hc-surface-2 p-3"
          data-testid="etiquetas-previa"
        >
          {etiquetas.map((e) => <EtiquetaProducto key={e.clave} etiqueta={e} />)}
        </div>
      )}
      {createPortal(
        <div id="hc-etiquetas-impresion">
          {paginas.map((pagina) => (
            <div key={pagina[0].clave} className="hc-etq-pagina">
              {pagina.map((e) => <EtiquetaProducto key={e.clave} etiqueta={e} />)}
            </div>
          ))}
        </div>,
        document.body,
      )}
    </main>
  )
}
