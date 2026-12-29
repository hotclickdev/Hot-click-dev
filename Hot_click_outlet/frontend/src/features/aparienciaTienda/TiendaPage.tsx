import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useLocation, useSearchParams } from 'react-router-dom'
import { useQueryClient } from '@tanstack/react-query'
import BarraPestanas from '@/components/ui/BarraPestanas'
import { useToast } from '@/components/ui/Toast'
import { temasTiendaActivo } from '@/config/featureFlags'
import { mensajeErrorEmpresa } from '@/pages/admin/mi-empresa/miEmpresaHelpers'
import { DatosNegocioPage } from '@/prototipo/compartido/DatosNegocioPage'
import { PerfilPage } from '@/prototipo/compartido/PerfilPage'
import { empresaService } from '@/services/empresaService'
import useAuthStore from '@/store/authStore'
import useTenantStore from '@/store/tenantStore'
import { usePuedeSegmento } from '@/utils/capacidades'
import AparienciaTiendaPage from './AparienciaTiendaPage'
import { pestanaInicial, pestanasDisponibles, type PestanaTienda } from './tiendaPestanas'

/** Publica o pausa la tienda en el catálogo y deja el store al día. */
export async function fijarVisibilidadPublica(visibilidadPublica: boolean): Promise<void> {
  await empresaService.setVisibilidad(visibilidadPublica)
  useTenantStore.getState().setEmpresaStatus({ estadoEmpresa: 'ACTIVO', visibilidadPublica })
}

/**
 * Pantalla «Tienda»: junta lo que antes eran tres pantallas. Cada dato vive en un solo lugar:
 * «Datos del negocio» (nombre, contacto, descripción, zona, fiscal y la sección «Tú (responsable)» que antes era «Perfil»)
 * y «Apariencia» (logo, colores, patrón, fondo). Vive en `/apariencia` de cada panel; `?tab=` elige la pestaña
 * (`perfil` es alias de `negocio`). Sin el interruptor de temas no hay pestaña «Apariencia»; con una sola no se muestran pestañas.
 * Las secciones quedan montadas al cambiar de pestaña para no perder lo escrito; cada una guarda con su propio botón.
 */
export default function TiendaPage() {
  const { t } = useTranslation()
  const { pathname } = useLocation()
  const [params, setParams] = useSearchParams()
  const cache = useQueryClient()
  const toast = useToast()
  const puedeSeg = usePuedeSegmento()
  const empresaSlug = useAuthStore((s) => s.empresaSlug)
  const estadoEmpresa = useTenantStore((s) => s.estadoEmpresa)
  const visibilidadPublica = useTenantStore((s) => s.visibilidadPublica)
  const ocultaPorPlataforma = useTenantStore((s) => s.ocultaPorPlataforma)
  const [cambiandoVisibilidad, setCambiandoVisibilidad] = useState(false)

  const disponibles = pestanasDisponibles({ negocio: puedeSeg('negocio'), apariencia: temasTiendaActivo() })
  const activa = pestanaInicial(params.get('tab'), disponibles)

  function elegir(p: PestanaTienda) {
    setParams({ tab: p }, { replace: true })
  }

  /** Tras guardar «Datos del negocio», la Apariencia vuelve a pedir el negocio (sin tocar lo que se edita allí). */
  function guardado() {
    void cache.invalidateQueries({ queryKey: ['apariencia-tienda', 'negocio'] })
  }

  async function cambiarVisibilidad(visible: boolean) {
    if (cambiandoVisibilidad) return
    setCambiandoVisibilidad(true)
    try {
      await fijarVisibilidadPublica(visible)
      toast({
        message: t(visible ? 'aparienciaTienda.visibilidadPublica.publicada' : 'aparienciaTienda.visibilidadPublica.pausada'),
        type: 'success',
      })
    } catch (err) {
      toast({ message: mensajeErrorEmpresa(err, t('aparienciaTienda.visibilidadPublica.error')), type: 'error' })
    } finally {
      setCambiandoVisibilidad(false)
    }
  }

  const muestraVisibilidad = estadoEmpresa === 'ACTIVO' && !ocultaPorPlataforma

  return (
    <main className="px-5 pb-8 pt-8 md:px-12 md:pt-12">
      <div className="md:max-w-[1120px] xl:max-w-[1360px]">
        <h1 className="font-display text-[22px] font-bold text-hc-text md:text-[28px]">{t('aparienciaTienda.panel.titulo')}</h1>
        <p className="mt-0.5 text-sm text-hc-muted">{t('aparienciaTienda.panel.subtitulo')}</p>
        {empresaSlug && (
          <div className="mt-3">
            <a href={`/tienda/${encodeURIComponent(empresaSlug)}`} target="_blank" rel="noopener noreferrer" className="inline-flex min-h-11 items-center rounded-[12px] border border-hc-border bg-hc-surface px-4 text-sm font-semibold text-hc-text">
              {t('aparienciaTienda.verTiendaPublica')}
            </a>
          </div>
        )}

        {muestraVisibilidad && visibilidadPublica === false && (
          <div data-testid="visibilidad-publica" className="mt-3 rounded-[12px] border border-hc-border bg-hc-surface px-4 py-3 md:max-w-[760px]">
            <p className="text-sm text-hc-text">{t('aparienciaTienda.visibilidadPublica.aviso')}</p>
            <button
              type="button"
              onClick={() => void cambiarVisibilidad(true)}
              disabled={cambiandoVisibilidad}
              className="mt-2 inline-flex min-h-11 items-center justify-center rounded-[12px] bg-hc-primary-boton px-4 text-sm font-semibold text-hc-n-0 hover:bg-hc-primary-boton-hover active:bg-hc-primary-boton-press disabled:opacity-60"
            >
              {t('aparienciaTienda.visibilidadPublica.publicar')}
            </button>
          </div>
        )}
        {muestraVisibilidad && visibilidadPublica === true && (
          <div data-testid="visibilidad-publica" className="mt-3">
            <button
              type="button"
              onClick={() => void cambiarVisibilidad(false)}
              disabled={cambiandoVisibilidad}
              className="inline-flex min-h-11 items-center justify-center rounded-[12px] border border-hc-border bg-hc-surface px-4 text-sm font-semibold text-hc-text disabled:opacity-60"
            >
              {t('aparienciaTienda.visibilidadPublica.pausar')}
            </button>
          </div>
        )}

        {disponibles.length > 1 && (
        <>
        <BarraPestanas
          pestanas={disponibles}
          activa={activa}
          onElegir={elegir}
          idPrefijo="tienda"
          etiqueta={t('aparienciaTienda.panel.pestanas.etiqueta')}
          textoDe={(p) => t(`aparienciaTienda.panel.pestanas.${p}`)}
        />
        <p className="mt-2 text-xs text-hc-muted">{t('aparienciaTienda.panel.guardaPorSeccion')}</p>
        </>
        )}

        {disponibles.includes('negocio') && (
          <div role="tabpanel" id="tienda-panel-negocio" aria-labelledby="tienda-tab-negocio" hidden={activa !== 'negocio'} className="mt-6 md:max-w-[760px]">
            <DatosNegocioPage volverA={pathname} soloFormulario sinApariencia={temasTiendaActivo()} conPersona onGuardado={guardado} />
          </div>
        )}
        {disponibles.includes('apariencia') && (
          <div role="tabpanel" id="tienda-panel-apariencia" aria-labelledby="tienda-tab-apariencia" hidden={activa !== 'apariencia'} className="mt-6">
            <AparienciaTiendaPage incrustada />
          </div>
        )}
        {disponibles.includes('perfil') && (
          <div role="tabpanel" id="tienda-panel-perfil" aria-labelledby="tienda-tab-perfil" hidden={activa !== 'perfil'} className="mt-6 md:max-w-[760px]">
            <p className="mb-4 text-sm text-hc-muted">{t('aparienciaTienda.panel.perfilAyuda')}</p>
            <PerfilPage volverA={pathname} soloFormulario soloPersona onGuardado={guardado} />
          </div>
        )}
      </div>
    </main>
  )
}
