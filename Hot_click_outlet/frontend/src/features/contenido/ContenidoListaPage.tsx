import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Link, useLocation } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { contenidoService, type ContenidoVista } from '@/services/contenidoService'
import { usePuede } from '@/utils/capacidades'
import { BTN_CONTORNO, BTN_PRIMARIO, CHIP_ESTADO, ENLACE, TARJETA, TEXTO_ERROR } from './estilos'
import { useBaseContenido } from './useBaseContenido'

const AVISO_TONO: Record<string, string> = {
  PUBLICADO: 'bg-hc-success-bg text-hc-success-text',
  EN_REVISION: 'bg-hc-warning-bg text-hc-warning',
  BORRADOR: 'bg-hc-n-100 text-hc-text',
}

/** Lista del contenido del vendedor: estado, motivo si lo rechazaron, editar y borrar. */
export default function ContenidoListaPage() {
  const { t } = useTranslation()
  const base = useBaseContenido()
  const cliente = useQueryClient()
  const puedeEditar = usePuede('editar')
  const aviso = (useLocation().state as { aviso?: string } | null)?.aviso
  const [porBorrar, setPorBorrar] = useState<ContenidoVista | null>(null)
  const { data, isLoading, isError, refetch } = useQuery({
    queryKey: ['contenido', 'lista'],
    queryFn: () => contenidoService.listar(0, 50),
  })
  const borrar = useMutation({
    mutationFn: (id: number) => contenidoService.borrar(id),
    onSuccess: () => { setPorBorrar(null); void cliente.invalidateQueries({ queryKey: ['contenido'] }) },
  })
  const items = data?.items ?? []

  return (
    <div className="mx-auto flex max-w-3xl flex-col gap-4 px-4 py-5">
      <header className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <h1 className="font-display text-[22px] font-bold leading-tight text-hc-text">{t('contenido.titulo')}</h1>
          <p className="mt-0.5 text-sm text-hc-muted">{t('contenido.subtitulo')}</p>
        </div>
        {puedeEditar && <Link to={`${base}/contenido/nuevo`} className={BTN_PRIMARIO}>{t('contenido.nuevo')}</Link>}
      </header>

      {aviso && AVISO_TONO[aviso] && (
        <p role="status" className={`rounded-[12px] px-4 py-3 text-sm font-semibold ${AVISO_TONO[aviso]}`}>
          {aviso === 'BORRADOR' ? t('contenido.form.guardado') : t(`contenido.publicacion.${aviso}`)}
        </p>
      )}

      {isLoading && <p className="text-sm text-hc-muted">{t('contenido.cargando')}</p>}
      {isError && (
        <div role="alert" className="flex flex-col items-start gap-2">
          <p className={TEXTO_ERROR}>{t('contenido.errorCarga')}</p>
          <button type="button" className={BTN_CONTORNO} onClick={() => void refetch()}>{t('contenido.reintentar')}</button>
        </div>
      )}
      {data && items.length === 0 && (
        <div className={`${TARJETA} text-center`}>
          <p className="font-display text-base font-bold text-hc-text">{t('contenido.vacio')}</p>
          <p className="mt-1 text-sm text-hc-muted">{t('contenido.vacioDetalle')}</p>
        </div>
      )}

      <ul className="flex flex-col gap-3">
        {items.map((c) => {
          const portada = c.imagenes?.[0] ?? c.posterUrl
          return (
            <li key={c.id} className={`${TARJETA} flex gap-3`}>
              {portada ? (
                <img src={portada} alt="" className="size-16 shrink-0 rounded-[10px] object-cover" />
              ) : (
                <div className="size-16 shrink-0 rounded-[10px] bg-hc-surface-2" aria-hidden="true" />
              )}
              <div className="flex min-w-0 flex-1 flex-col gap-1.5">
                <div className="flex flex-wrap items-center gap-2">
                  <h2 className="font-display text-base font-bold text-hc-text">{c.titulo || t('contenido.sinTitulo')}</h2>
                  <span className={`rounded-full px-2.5 py-0.5 text-xs font-semibold ${CHIP_ESTADO[c.estado] ?? ''}`}>
                    {t(`contenido.estado.${c.estado}`)}
                  </span>
                </div>
                <p className="text-xs text-hc-muted">
                  {t(`contenido.tipos.${c.tipo}.titulo`)}
                  {c.estado === 'PUBLICADO' ? ` · ${t('contenido.vistas', { count: c.vistas })}` : ''}
                </p>
                {c.estado === 'RECHAZADO' && c.motivo && (
                  <p className={TEXTO_ERROR}>{t('contenido.motivoRechazo', { motivo: c.motivo })}</p>
                )}
                {puedeEditar && (porBorrar?.id === c.id ? (
                  <div role="alert" className="flex flex-col gap-2">
                    <p className="text-sm text-hc-text">{t('contenido.borrarPregunta', { titulo: c.titulo })}</p>
                    {borrar.isError && <p className={TEXTO_ERROR}>{t('contenido.errorBorrar')}</p>}
                    <div className="flex gap-2">
                      <button type="button" className={BTN_PRIMARIO} disabled={borrar.isPending} onClick={() => borrar.mutate(c.id)}>{t('contenido.borrarSi')}</button>
                      <button type="button" className={BTN_CONTORNO} onClick={() => setPorBorrar(null)}>{t('contenido.cancelar')}</button>
                    </div>
                  </div>
                ) : (
                  <div className="flex gap-4">
                    <Link to={`${base}/contenido/${c.id}/editar`} className={`${ENLACE} inline-flex min-h-11 items-center text-sm`}>{t('contenido.editar')}</Link>
                    <button type="button" className="min-h-11 text-sm font-semibold text-hc-primary-text underline" onClick={() => { borrar.reset(); setPorBorrar(c) }}>
                      {t('contenido.borrar')}
                    </button>
                  </div>
                ))}
              </div>
            </li>
          )
        })}
      </ul>
    </div>
  )
}
