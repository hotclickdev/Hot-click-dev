import { useState } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { useTranslation } from 'react-i18next'
import { clasificarErrorContenido } from './contenidoErrores'
import { contenidoAdminService, type ContenidoEnRevision } from '@/services/contenidoService'
import { BTN_CONTORNO, BTN_PRIMARIO, CAMPO, TARJETA, TEXTO_ERROR } from './estilos'

/** Pestaña «Contenido en revisión» de la cola de moderación de imágenes: fotos, video y textos, con aprobar y rechazar con motivo. */
export default function ContenidoRevisionAdmin() {
  const { t } = useTranslation()
  const { data, isLoading, isError } = useQuery({
    queryKey: ['contenido', 'admin', 'EN_REVISION'],
    queryFn: () => contenidoAdminService.listar('EN_REVISION', 0, 50),
  })
  if (isLoading) return <p className="text-sm text-hc-muted">…</p>
  if (isError) return <p role="alert" className={TEXTO_ERROR}>{t('contenido.admin.errorCarga')}</p>
  const items = data?.items ?? []
  if (items.length === 0) return <p className="text-sm text-hc-muted">{t('contenido.admin.vacio')}</p>
  return (
    <ul className="grid gap-3 md:grid-cols-2">
      {items.map((it) => <FilaContenido key={it.contenido.id} item={it} />)}
    </ul>
  )
}

function FilaContenido({ item }: Readonly<{ item: ContenidoEnRevision }>) {
  const { t } = useTranslation()
  const cliente = useQueryClient()
  const c = item.contenido
  const [motivo, setMotivo] = useState('')
  const [ocupado, setOcupado] = useState(false)
  const [error, setError] = useState<'cambio' | 'general' | null>(null)

  async function decidir(accion: () => Promise<unknown>) {
    setOcupado(true)
    setError(null)
    try {
      await accion()
      await cliente.invalidateQueries({ queryKey: ['contenido', 'admin'] })
    } catch (err) {
      console.error(err)
      const cambio = clasificarErrorContenido(err).categoria === 'CONTENIDO_CAMBIO'
      setError(cambio ? 'cambio' : 'general')
      // Recarga el detalle para que el admin vea lo que cambió el vendedor.
      if (cambio) await cliente.invalidateQueries({ queryKey: ['contenido', 'admin'] })
    } finally {
      setOcupado(false)
    }
  }

  const pasos = c.pasos ?? []
  return (
    <li className={`${TARJETA} flex flex-col gap-3`}>
      <div>
        <h3 className="font-display text-base font-bold text-hc-text">{c.titulo}</h3>
        <p className="text-xs text-hc-muted">
          {t(`contenido.tipos.${c.tipo}.titulo`)} · {t('contenido.admin.negocio', { id: c.empresaId })}
        </p>
      </div>
      {c.imagenes.length > 0 && (
        <ul className="grid grid-cols-3 gap-2">
          {c.imagenes.map((url, i) => (
            <li key={url}><img src={url} alt={t('contenido.medios.fotoAlt', { n: i + 1 })} className="aspect-square w-full rounded-[10px] object-cover" /></li>
          ))}
        </ul>
      )}
      {item.videoRevisionUrl && (
        <video
          controls
          preload="metadata"
          src={item.videoRevisionUrl}
          poster={item.posterRevisionUrl ?? undefined}
          aria-label={t('contenido.admin.videoRevisionAlt')}
          className="w-full rounded-[10px]"
        />
      )}
      {c.videoUrl && (
        <p className="text-sm text-hc-text">
          {t('contenido.admin.videoEnlace')}:{' '}
          <span className="break-all text-hc-muted">{c.videoUrl}</span>
        </p>
      )}
      <div className="text-sm text-hc-text">
        <p className="text-xs font-semibold text-hc-muted">{t('contenido.admin.intro')}</p>
        <p className="whitespace-pre-line">{c.intro}</p>
      </div>
      {pasos.length > 0 && (
        <div className="text-sm text-hc-text">
          <p className="text-xs font-semibold text-hc-muted">{t('contenido.admin.pasos')}</p>
          <ol className="list-decimal pl-5">{pasos.map((p, i) => <li key={i}>{p}</li>)}</ol>
        </div>
      )}
      <label className="block text-[13px] font-semibold text-hc-muted">
        <span>{t('contenido.admin.motivo')}</span>
        <input value={motivo} maxLength={300} onChange={(e) => setMotivo(e.target.value)} className={`mt-1 ${CAMPO}`} />
      </label>
      {error && <p role="alert" className={TEXTO_ERROR}>{error === 'cambio' ? t('contenido.admin.contenidoCambio') : t('contenido.admin.errorDecision')}</p>}
      <div className="flex flex-wrap gap-2">
        <button type="button" className={BTN_PRIMARIO} disabled={ocupado} onClick={() => void decidir(() => contenidoAdminService.aprobar(c.id, c.actualizadoEn))}>
          {t('contenido.admin.aprobar')}
        </button>
        <button
          type="button"
          className={BTN_CONTORNO}
          disabled={ocupado || motivo.trim().length < 3}
          onClick={() => void decidir(() => contenidoAdminService.rechazar(c.id, motivo.trim()))}
        >
          {t('contenido.admin.rechazar')}
        </button>
      </div>
    </li>
  )
}
