import { useEffect, useRef, useState } from 'react'
import { keepPreviousData, useInfiniteQuery, useQueryClient } from '@tanstack/react-query'
import { useTranslation } from 'react-i18next'
import { clasificarErrorContenido } from './contenidoErrores'
import { haySiguiente, totalVigente, unirPaginas } from './revisionPaginas'
import { contenidoAdminService, type ContenidoEnRevision } from '@/services/contenidoService'
import { BTN_CONTORNO, BTN_PRIMARIO, CAMPO, TARJETA, TEXTO_ERROR } from './estilos'

const TAMANO_PAGINA = 50

/** Pestaña «Contenido en revisión» de la cola de moderación de imágenes: fotos, video y textos, con aprobar y rechazar con motivo. */
export default function ContenidoRevisionAdmin() {
  const { t } = useTranslation()
  const titulos = useRef(new Map<number, HTMLHeadingElement>())
  const textoVacio = useRef<HTMLParagraphElement | null>(null)
  // `undefined` = nada pendiente; `null` = enfocar el texto de lista vacía; número = el título de esa tarjeta.
  const [focoPendiente, setFocoPendiente] = useState<number | null | undefined>(undefined)
  const [estado, setEstado] = useState<'EN_REVISION' | 'PUBLICADO'>('EN_REVISION')
  const { data, isLoading, isFetching, isError, refetch, fetchNextPage, hasNextPage, isFetchNextPageError } = useInfiniteQuery({
    queryKey: ['contenido', 'admin', estado],
    initialPageParam: 0,
    placeholderData: keepPreviousData,
    queryFn: ({ pageParam }) => contenidoAdminService.listar(estado, pageParam, TAMANO_PAGINA),
    // «Ver más» pide solo la página siguiente; con el total cubierto no hay siguiente.
    getNextPageParam: (_ultima, paginas) => (haySiguiente(paginas) ? paginas.length : undefined),
  })
  const paginasData = data?.pages ?? []
  const items = unirPaginas(paginasData.map((p) => p.items))
  const total = totalVigente(paginasData)

  useEffect(() => {
    if (focoPendiente === undefined) return
    if (focoPendiente === null) textoVacio.current?.focus()
    else titulos.current.get(focoPendiente)?.focus()
    setFocoPendiente(undefined)
  }, [focoPendiente])

  if (isLoading) return <output className="text-sm text-hc-muted">{t('contenido.admin.cargando')}</output>

  const reintento = (
    <button type="button" className={BTN_CONTORNO} onClick={() => void (isFetchNextPageError ? fetchNextPage() : refetch())}>
      {t('contenido.reintentar')}
    </button>
  )
  if (isError && items.length === 0) {
    return (
      <div className="flex flex-col items-start gap-2">
        <p role="alert" className={TEXTO_ERROR}>{t('contenido.admin.errorCarga')}</p>
        {reintento}
      </div>
    )
  }

  return (
    <div className="flex flex-col gap-3">
      <div className="flex flex-wrap gap-2">
        {(['EN_REVISION', 'PUBLICADO'] as const).map((e) => (
          <button key={e} type="button" aria-pressed={estado === e} className={estado === e ? BTN_PRIMARIO : BTN_CONTORNO} onClick={() => setEstado(e)}>
            {t(e === 'PUBLICADO' ? 'contenido.admin.publicados' : 'contenido.admin.porRevisar')}
          </button>
        ))}
      </div>
      {isError && (
        <div className="flex items-center gap-3">
          <p role="alert" className={TEXTO_ERROR}>{t('contenido.admin.errorCarga')}</p>
          {reintento}
        </div>
      )}
      {items.length === 0 ? (
        <p tabIndex={-1} ref={textoVacio} className="text-sm text-hc-muted focus:outline-none">{t(estado === 'PUBLICADO' ? 'contenido.admin.vacioPublicados' : 'contenido.admin.vacio')}</p>
      ) : (
        <>
          {total !== null && <p className="text-sm font-semibold text-hc-muted">{items.length} / {total}</p>}
          <ul className="grid gap-3 md:grid-cols-2">
            {items.map((it, i) => (
              <FilaContenido
                key={it.contenido.id}
                item={it}
                registrarTitulo={(el) => {
                  if (el) titulos.current.set(it.contenido.id, el)
                  else titulos.current.delete(it.contenido.id)
                }}
                // Si la decisión era el último ítem cargado, el foco vuelve a la tarjeta anterior (la lista no se vacía).
                siguienteId={items[i + 1]?.contenido.id ?? items[i - 1]?.contenido.id ?? null}
                alTerminar={setFocoPendiente}
              />
            ))}
          </ul>
          {hasNextPage && (
            <button type="button" className={BTN_CONTORNO} disabled={isFetching} onClick={() => void fetchNextPage()}>
              {t('contenido.admin.verMas')}
            </button>
          )}
        </>
      )}
    </div>
  )
}

function FilaContenido({
  item,
  registrarTitulo,
  siguienteId,
  alTerminar,
}: Readonly<{
  item: ContenidoEnRevision
  registrarTitulo: (el: HTMLHeadingElement | null) => void
  siguienteId: number | null
  alTerminar: (foco: number | null) => void
}>) {
  const { t } = useTranslation()
  const cliente = useQueryClient()
  const c = item.contenido
  const publicado = c.estado === 'PUBLICADO'
  const video = item.videoRevisionUrl ?? (publicado ? c.videoArchivoUrl : null)
  const [motivo, setMotivo] = useState('')
  const [ocupado, setOcupado] = useState(false)
  const [error, setError] = useState<'cambio' | 'general' | null>(null)
  // Referencia por tarjeta: dos toques rápidos no mandan dos decisiones.
  const enVuelo = useRef(false)

  async function decidir(accion: () => Promise<unknown>) {
    if (enVuelo.current) return
    enVuelo.current = true
    setOcupado(true)
    setError(null)
    try {
      await accion()
      await cliente.invalidateQueries({ queryKey: ['contenido', 'admin'] })
      alTerminar(siguienteId)
    } catch (err) {
      console.error(err)
      const cambio = clasificarErrorContenido(err).categoria === 'CONTENIDO_CAMBIO'
      setError(cambio ? 'cambio' : 'general')
      // Recarga el detalle para que el admin vea lo que cambió el vendedor; el motivo y el aviso se conservan.
      if (cambio) await cliente.invalidateQueries({ queryKey: ['contenido', 'admin'] })
    } finally {
      enVuelo.current = false
      setOcupado(false)
    }
  }

  const pasos = c.pasos ?? []
  return (
    <li className={`${TARJETA} flex flex-col gap-3`}>
      <div>
        <h3 tabIndex={-1} ref={registrarTitulo} className="font-display text-base font-bold text-hc-text focus:outline-none">{c.titulo}</h3>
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
      {video && (
        <video
          controls
          preload="metadata"
          src={video}
          poster={item.posterRevisionUrl ?? c.posterUrl ?? undefined}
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
        {!publicado && (
          <button type="button" className={BTN_PRIMARIO} disabled={ocupado} onClick={() => void decidir(() => contenidoAdminService.aprobar(c.id, c.actualizadoEn))}>
            {t('contenido.admin.aprobar')}
          </button>
        )}
        <button
          type="button"
          className={BTN_CONTORNO}
          disabled={ocupado || motivo.trim().length < 3}
          onClick={() => void decidir(() => contenidoAdminService.rechazar(c.id, motivo.trim()))}
        >
          {t(publicado ? 'contenido.admin.retirar' : 'contenido.admin.rechazar')}
        </button>
      </div>
    </li>
  )
}
