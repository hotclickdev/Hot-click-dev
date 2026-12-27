import { useRef, type KeyboardEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useLocation, useSearchParams } from 'react-router-dom'
import { useQueryClient } from '@tanstack/react-query'
import { temasTiendaActivo } from '@/config/featureFlags'
import { DatosNegocioPage } from '@/prototipo/compartido/DatosNegocioPage'
import { PerfilPage } from '@/prototipo/compartido/PerfilPage'
import useAuthStore from '@/store/authStore'
import { usePuedeSegmento } from '@/utils/capacidades'
import AparienciaTiendaPage from './AparienciaTiendaPage'
import { pestanaInicial, pestanasDisponibles, type PestanaTienda } from './tiendaPestanas'

/**
 * Pantalla «Tienda»: junta lo que antes eran tres pantallas (Datos del negocio, Apariencia y Perfil) en pestañas,
 * sin repetir campos. Vive en `/apariencia` de cada panel; `?tab=` elige la pestaña. Sin el interruptor de temas
 * no hay pestaña «Apariencia».
 */
export default function TiendaPage() {
  const { t } = useTranslation()
  const { pathname } = useLocation()
  const [params, setParams] = useSearchParams()
  const cache = useQueryClient()
  const puedeSeg = usePuedeSegmento()
  const empresaSlug = useAuthStore((s) => s.empresaSlug)
  const refs = useRef<Partial<Record<PestanaTienda, HTMLButtonElement | null>>>({})

  const disponibles = pestanasDisponibles({ negocio: puedeSeg('negocio'), apariencia: temasTiendaActivo() })
  const activa = pestanaInicial(params.get('tab'), disponibles)
  // Panel donde vive esta pantalla (/pyme, /emprendedor, /negocio-plus): de ahí sale la vista de la tienda dentro del panel.
  const rutaTiendaPanel = `${pathname.replace(/\/apariencia\/?$/, '')}/tienda`

  function elegir(p: PestanaTienda) {
    setParams({ tab: p }, { replace: true })
    refs.current[p]?.focus()
  }

  function alTeclear(e: KeyboardEvent<HTMLButtonElement>, i: number) {
    const paso = e.key === 'ArrowRight' ? 1 : e.key === 'ArrowLeft' ? -1 : 0
    const destino = e.key === 'Home' ? 0 : e.key === 'End' ? disponibles.length - 1 : i + paso
    if (destino === i && e.key !== 'Home' && e.key !== 'End') return
    const siguiente = disponibles[(destino + disponibles.length) % disponibles.length]
    if (!siguiente) return
    e.preventDefault()
    elegir(siguiente)
  }

  /** Tras guardar en otra pestaña, la Apariencia vuelve a pedir el negocio para no mostrar datos viejos. */
  function guardado() {
    cache.removeQueries({ queryKey: ['apariencia-tienda'] })
  }

  return (
    <main className="px-5 pb-8 pt-8 md:px-12 md:pt-12">
      <div className="md:max-w-[1120px] xl:max-w-[1360px]">
        <h1 className="font-display text-[22px] font-bold text-hc-text md:text-[28px]">{t('aparienciaTienda.panel.titulo')}</h1>
        <p className="mt-0.5 text-sm text-hc-muted">{t('aparienciaTienda.panel.subtitulo')}</p>
        <div className="mt-3 flex flex-wrap gap-2">
          <Link to={rutaTiendaPanel} className="inline-flex min-h-11 items-center rounded-[12px] border border-hc-border bg-hc-surface px-4 text-sm font-semibold text-hc-text">
            {t('aparienciaTienda.panel.verEnPanel')}
          </Link>
          {empresaSlug && (
            <a href={`/tienda/${encodeURIComponent(empresaSlug)}`} target="_blank" rel="noopener noreferrer" className="inline-flex min-h-11 items-center rounded-[12px] border border-hc-border bg-hc-surface px-4 text-sm font-semibold text-hc-text">
              {t('aparienciaTienda.verTiendaPublica')}
            </a>
          )}
        </div>

        <div role="tablist" aria-label={t('aparienciaTienda.panel.pestanas.etiqueta')} className="mt-5 flex gap-1 overflow-x-auto border-b border-hc-border">
          {disponibles.map((p, i) => (
            <button
              key={p}
              ref={(el) => { refs.current[p] = el }}
              type="button"
              role="tab"
              id={`tienda-tab-${p}`}
              aria-selected={p === activa}
              aria-controls={`tienda-panel-${p}`}
              tabIndex={p === activa ? 0 : -1}
              onClick={() => elegir(p)}
              onKeyDown={(e) => alTeclear(e, i)}
              className={`min-h-11 shrink-0 border-b-2 px-4 text-sm font-semibold ${p === activa ? 'border-hc-accent text-hc-text' : 'border-transparent text-hc-muted hover:text-hc-text'}`}
            >
              {t(`aparienciaTienda.panel.pestanas.${p}`)}
            </button>
          ))}
        </div>

        <div role="tabpanel" id={`tienda-panel-${activa}`} aria-labelledby={`tienda-tab-${activa}`} className="mt-6">
          {activa === 'negocio' && (
            <div className="md:max-w-[760px]">
              <DatosNegocioPage volverA={pathname} soloFormulario sinApariencia={temasTiendaActivo()} onGuardado={guardado} />
            </div>
          )}
          {activa === 'apariencia' && <AparienciaTiendaPage incrustada />}
          {activa === 'perfil' && (
            <div className="md:max-w-[760px]">
              <p className="mb-4 text-sm text-hc-muted">{t('aparienciaTienda.panel.perfilAyuda')}</p>
              <PerfilPage volverA={pathname} soloFormulario soloPersona onGuardado={guardado} />
            </div>
          )}
        </div>
      </div>
    </main>
  )
}
