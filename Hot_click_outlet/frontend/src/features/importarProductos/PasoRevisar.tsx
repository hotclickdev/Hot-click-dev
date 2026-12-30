import { Fragment, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { BTN_CONTORNO, BTN_PRIMARIO, TARJETA, TEXTO_ERROR, chipOpcion } from '@/features/contenido/estilos'
import { formatMiles, formatPrice } from '@/utils/format'
import TituloPaso from './TituloPaso'
import type { FilaValidada, Problema } from './tipos'

const POR_PAGINA = 50

type Filtro = 'todas' | 'errores' | 'avisos'

type Props = Readonly<{
  filas: readonly FilaValidada[]
  publicar: boolean
  alPublicar: (valor: boolean) => void
  alVolver: () => void
  alImportar: () => void
}>

function ListaProblemas({ problemas, clase }: Readonly<{ problemas: readonly Problema[]; clase: string }>) {
  const { t } = useTranslation()
  if (problemas.length === 0) return null
  return (
    <ul className={clase}>
      {problemas.map((p) => <li key={p.codigo}>{t(`importarProductos.problemas.${p.codigo}`, p.datos)}</li>)}
    </ul>
  )
}

function EstadoFila({ fila }: Readonly<{ fila: FilaValidada }>) {
  const { t } = useTranslation()
  return (
    <>
      {fila.errores.length === 0 && (
        <span className="font-semibold text-hc-success-text">{t('importarProductos.revisar.lista')}</span>
      )}
      <ListaProblemas problemas={fila.errores} clase={TEXTO_ERROR} />
      <ListaProblemas problemas={fila.avisos} clase="text-xs text-hc-muted" />
    </>
  )
}

export default function PasoRevisar({ filas, publicar, alPublicar, alVolver, alImportar }: Props) {
  const { t } = useTranslation()
  const [filtro, setFiltro] = useState<Filtro>('todas')
  const [pagina, setPagina] = useState(0)

  const conErrores = filas.filter((f) => f.errores.length > 0)
  const conAvisos = filas.filter((f) => f.errores.length === 0 && f.avisos.length > 0)
  const validas = filas.length - conErrores.length
  const grupos: Record<Filtro, readonly FilaValidada[]> = { todas: filas, errores: conErrores, avisos: conAvisos }
  const visibles = grupos[filtro]
  const paginas = Math.max(1, Math.ceil(visibles.length / POR_PAGINA))
  const pagina0 = visibles.slice(pagina * POR_PAGINA, (pagina + 1) * POR_PAGINA)

  return (
    <div className="flex flex-col gap-4">
      <div>
        <TituloPaso>{t('importarProductos.revisar.titulo')}</TituloPaso>
        <p role="status" className="mt-1 text-sm text-hc-muted">
          {t('importarProductos.revisar.listas', { count: validas })}
          {' '}
          {conErrores.length > 0 && t('importarProductos.revisar.conErrores', { count: conErrores.length })}
        </p>
      </div>

      <div role="group" aria-label={t('importarProductos.revisar.filtrar')} className="flex flex-wrap gap-2">
        {(['todas', 'errores', 'avisos'] as const).map((f) => (
          <button
            key={f}
            type="button"
            aria-pressed={filtro === f}
            className={`${chipOpcion(filtro === f)} min-h-11`}
            onClick={() => { setFiltro(f); setPagina(0) }}
          >
            {t(`importarProductos.revisar.filtros.${f}`)} ({grupos[f].length})
          </button>
        ))}
      </div>

      {/* En el celular el estado va en una línea propia bajo el producto, para leer el motivo sin desplazar la tabla. */}
      <div
        role="region"
        aria-label={t('importarProductos.revisar.tabla')}
        tabIndex={0}
        className="overflow-x-auto rounded-[14px] border border-hc-border bg-hc-surface focus-visible:outline-2 focus-visible:outline-hc-blue-600"
      >
        <table className="w-full text-left sm:min-w-[640px] text-sm text-hc-text">
          <thead className="bg-hc-n-100 text-xs text-hc-muted">
            <tr>
              <th scope="col" className="px-3 py-2 font-semibold">{t('importarProductos.revisar.fila')}</th>
              <th scope="col" className="px-3 py-2 font-semibold">{t('importarProductos.campos.nombre')}</th>
              <th scope="col" className="px-3 py-2 text-right font-semibold">{t('importarProductos.campos.precio')}</th>
              <th scope="col" className="px-3 py-2 text-right font-semibold">{t('importarProductos.campos.stock')}</th>
              <th scope="col" className="px-3 py-2 font-semibold">{t('importarProductos.campos.categoria')}</th>
              <th scope="col" className="hidden px-3 py-2 font-semibold sm:table-cell">{t('importarProductos.revisar.estado')}</th>
            </tr>
          </thead>
          <tbody>
            {pagina0.map((f) => (
              <Fragment key={f.numero}>
                <tr className={`border-t border-hc-border align-top ${f.errores.length > 0 ? 'bg-hc-danger-bg' : ''}`}>
                  <th scope="row" className="px-3 py-2 font-normal text-hc-muted">{f.numero}</th>
                  <td className="max-w-[220px] break-words px-3 py-2">
                    <span className="font-semibold">{f.nombre || '—'}</span>
                    {(f.sku || f.barcode) && (
                      <span className="block text-xs text-hc-muted">{[f.sku, f.barcode].filter(Boolean).join(' · ')}</span>
                    )}
                  </td>
                  <td className="whitespace-nowrap px-3 py-2 text-right">{f.precio === null ? '—' : formatPrice(f.precio)}</td>
                  <td className="px-3 py-2 text-right">{f.stock === null ? '—' : formatMiles(f.stock)}</td>
                  <td className="px-3 py-2">{f.categoria || '—'}</td>
                  <td className="hidden px-3 py-2 sm:table-cell"><EstadoFila fila={f} /></td>
                </tr>
                <tr className={`sm:hidden ${f.errores.length > 0 ? 'bg-hc-danger-bg' : ''}`}>
                  <td />
                  <td colSpan={4} className="break-words px-3 pb-3"><EstadoFila fila={f} /></td>
                </tr>
              </Fragment>
            ))}
          </tbody>
        </table>
        {visibles.length === 0 && <p className="p-4 text-sm text-hc-muted">{t('importarProductos.revisar.sinFilas')}</p>}
      </div>

      {paginas > 1 && (
        <nav aria-label={t('importarProductos.revisar.paginas')} className="flex items-center gap-3">
          <button type="button" className={BTN_CONTORNO} disabled={pagina === 0} onClick={() => setPagina(pagina - 1)}>
            {t('importarProductos.revisar.anterior')}
          </button>
          <span aria-live="polite" className="text-sm text-hc-muted">
            {t('importarProductos.revisar.pagina', { pagina: pagina + 1, total: paginas })}
          </span>
          <button type="button" className={BTN_CONTORNO} disabled={pagina + 1 >= paginas} onClick={() => setPagina(pagina + 1)}>
            {t('importarProductos.revisar.siguiente')}
          </button>
        </nav>
      )}

      <label className={`${TARJETA} flex cursor-pointer items-start gap-3`}>
        <input
          type="checkbox"
          className="mt-0.5 size-5 shrink-0 accent-hc-blue-600"
          checked={publicar}
          aria-describedby="importar-publicar-ayuda"
          onChange={(e) => alPublicar(e.target.checked)}
        />
        <span>
          <span className="block text-sm font-semibold text-hc-text">{t('importarProductos.revisar.publicar')}</span>
          <span id="importar-publicar-ayuda" className="block text-xs text-hc-muted">{t('importarProductos.revisar.publicarAyuda')}</span>
        </span>
      </label>

      <div className="flex flex-wrap gap-2">
        <button type="button" className={BTN_CONTORNO} onClick={alVolver}>{t('importarProductos.revisar.volver')}</button>
        <button type="button" className={BTN_PRIMARIO} disabled={validas === 0} onClick={alImportar}>
          {t('importarProductos.revisar.importar', { count: validas })}
        </button>
      </div>
    </div>
  )
}
