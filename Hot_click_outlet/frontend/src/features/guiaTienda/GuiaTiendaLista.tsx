import { Link } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { rutaSeller } from '@/prototipo/compartido/plan'
import { segmentoDestino, type CtxGuiaTienda, type PasoGuia } from './guiaTiendaPasos'
import { useEsDuenoParaGuia, useGuiaTienda } from './useGuiaTienda'

type Props = {
  planPanel: NonNullable<CtxGuiaTienda['planPanel']>
  basePath: string
}

/**
 * «Dejá tu tienda lista»: barra de progreso y lista de pasos en el Menú Principal del dueño.
 * Se oculta sola al completar los 8 pasos obligatorios; el dueño puede ocultarla y volver a mostrarla.
 */
export default function GuiaTiendaLista(props: Readonly<Props>) {
  const esDueno = useEsDuenoParaGuia()
  if (!esDueno) return null
  return <GuiaTiendaContenido {...props} />
}

function GuiaTiendaContenido({ planPanel, basePath }: Readonly<Props>) {
  const { t } = useTranslation()
  const { guia, pref, cambiarPref, cargando } = useGuiaTienda(planPanel, true)

  if (cargando || guia.completa) return null

  if (pref.oculta) {
    return (
      <button
        type="button"
        data-testid="guia-tienda-mostrar"
        onClick={() => cambiarPref({ oculta: false })}
        className="mb-3 min-h-11 w-full rounded-xl border border-hc-border bg-hc-surface px-4 text-left text-sm font-semibold text-hc-text"
      >
        {t('admin.vendedor.guiaTienda.mostrar', { hechos: guia.hechos, total: guia.total })}
      </button>
    )
  }

  const idTitulo = 'guia-tienda-titulo'
  const resumen = guia.siguiente
    ? t('admin.vendedor.guiaTienda.resumenSiguiente', {
      hechos: guia.hechos, total: guia.total, paso: t(`admin.vendedor.guiaTienda.paso.${guia.siguiente.id}.titulo`),
    })
    : t('admin.vendedor.guiaTienda.resumenEspera', { hechos: guia.hechos, total: guia.total })

  return (
    <section
      data-testid="guia-tienda"
      data-mm="seller-guia-tienda"
      aria-labelledby={idTitulo}
      className="mb-4 w-full rounded-2xl border border-hc-border bg-hc-surface p-4 text-left"
    >
      <div className="flex items-start justify-between gap-3">
        <div className="min-w-0 flex-1">
          <h2 id={idTitulo} className="text-sm font-bold text-hc-text">{t('admin.vendedor.guiaTienda.titulo')}</h2>
          <p className="mt-1 text-xs text-hc-muted" aria-live="polite">{resumen}</p>
        </div>
        <button
          type="button"
          onClick={() => cambiarPref({ colapsada: !pref.colapsada })}
          aria-expanded={!pref.colapsada}
          aria-controls="guia-tienda-lista"
          className="min-h-11 shrink-0 rounded-lg px-3 text-xs font-bold text-hc-text underline"
        >
          {pref.colapsada ? t('admin.vendedor.guiaTienda.expandir') : t('admin.vendedor.guiaTienda.colapsar')}
        </button>
      </div>

      <div
        role="progressbar"
        aria-label={t('admin.vendedor.guiaTienda.titulo')}
        aria-valuemin={0}
        aria-valuemax={guia.total}
        aria-valuenow={guia.hechos}
        aria-valuetext={t('admin.vendedor.guiaTienda.progreso', { hechos: guia.hechos, total: guia.total })}
        className="mt-3 h-2 w-full overflow-hidden rounded-full"
        style={{ backgroundColor: 'var(--hc-surface-2)' }}
      >
        <div
          className="h-full rounded-full motion-safe:transition-[width]"
          style={{ width: `${guia.porcentaje}%`, backgroundColor: 'var(--hc-primary-boton)' }}
        />
      </div>

      {pref.colapsada ? null : (
        <>
          <ol id="guia-tienda-lista" className="mt-3 flex flex-col gap-2">
            {guia.pasos.map((paso) => (
              <FilaPaso key={paso.id} paso={paso} planPanel={planPanel} basePath={basePath} />
            ))}
          </ol>
          <button
            type="button"
            onClick={() => cambiarPref({ oculta: true })}
            className="mt-3 min-h-11 text-xs font-semibold text-hc-muted underline"
          >
            {t('admin.vendedor.guiaTienda.ocultar')}
          </button>
        </>
      )}
    </section>
  )
}

function FilaPaso({ paso, planPanel, basePath }: Readonly<{ paso: PasoGuia; planPanel: NonNullable<CtxGuiaTienda['planPanel']>; basePath: string }>) {
  const { t } = useTranslation()
  const base = 'admin.vendedor.guiaTienda'
  const hecho = paso.estado === 'hecho'
  const bloqueado = paso.estado === 'bloqueado'
  const siguiente = paso.estado === 'siguiente'
  const to = paso.destino ? rutaSeller(basePath, segmentoDestino(paso.destino, planPanel)) : null
  const textoEstado = hecho ? t(`${base}.estado.hecho`) : bloqueado ? t(`${base}.estado.bloqueado`) : null
  const aviso = paso.bloqueo ? t(`${base}.bloqueo.${paso.bloqueo}`) : paso.nota ? t(`${base}.nota.${paso.nota}`) : null

  return (
    <li
      data-testid={`guia-paso-${paso.id}`}
      data-estado={paso.estado}
      aria-disabled={bloqueado || undefined}
      className={`flex items-start gap-3 rounded-xl border border-hc-border px-3 py-2 ${bloqueado ? 'opacity-60' : ''}`}
      style={siguiente ? { borderColor: 'var(--hc-primary-boton)' } : bloqueado ? { backgroundColor: 'var(--hc-surface-2)' } : undefined}
    >
      <span
        aria-hidden
        className="mt-0.5 flex size-6 shrink-0 items-center justify-center rounded-full text-[11px] font-bold"
        style={hecho
          ? { backgroundColor: 'rgba(30,127,79,0.15)', color: '#1E7F4F' }
          : { backgroundColor: 'var(--hc-surface-2)', color: 'var(--hc-muted)' }}
      >
        {hecho ? '✓' : bloqueado ? '🔒' : '○'}
      </span>
      <div className="min-w-0 flex-1">
        <p className={`text-sm font-semibold ${hecho || bloqueado ? 'text-hc-muted' : 'text-hc-text'}`}>
          {t(`${base}.paso.${paso.id}.titulo`)}
          {paso.opcional ? <span className="ml-2 text-[11px] font-medium text-hc-muted">{t(`${base}.opcional`)}</span> : null}
          {paso.recomendado && !hecho ? <span className="ml-2 text-[11px] font-medium text-hc-muted">{t(`${base}.recomendado`)}</span> : null}
        </p>
        {hecho ? null : <p className="mt-0.5 text-xs text-hc-muted">{t(`${base}.paso.${paso.id}.texto`)}</p>}
        {paso.uso ? (
          <p className="mt-0.5 text-xs text-hc-muted">{t(`${base}.uso`, { actual: paso.uso.actual, max: paso.uso.max })}</p>
        ) : null}
        {aviso ? <p className="mt-1 text-xs font-medium text-hc-text">{aviso}</p> : null}
        {textoEstado ? <span className="sr-only">{textoEstado}{bloqueado ? `. ${t(`${base}.estado.bloqueadoAyuda`)}` : ''}</span> : null}
      </div>
      {to && !hecho && !bloqueado ? (
        <Link
          to={to}
          className={siguiente
            ? 'hc-btn hc-btn-primary flex min-h-11 shrink-0 items-center px-3 text-xs font-bold'
            : 'flex min-h-11 shrink-0 items-center rounded-xl border border-hc-border px-3 text-xs font-bold text-hc-text'}
        >
          {t(`${base}.ir`)}
        </Link>
      ) : null}
    </li>
  )
}
