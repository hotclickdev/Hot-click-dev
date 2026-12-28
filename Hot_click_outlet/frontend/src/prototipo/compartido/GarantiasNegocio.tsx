import { useState } from 'react'
import { Link } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { isAxiosError } from 'axios'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { garantiaService } from '@/services/garantiaService'
import { useToast } from '@/components/ui/Toast'
import { fechaCorta } from '@/pages/perfil/cuenta/cuentaHelpers'
import {
  CLASE_CHIP_GARANTIA, ESTADOS_GARANTIA, QUERY_GARANTIAS_NEGOCIO, estadoGarantia, etiquetaPedidoGarantia,
  garantiasAbiertas, listaGarantias, type EstadoGarantia, type SolicitudGarantiaItem,
} from '@/pages/solicitudes/garantiasHelpers'

type Props = Readonly<{
  /** Enlace al detalle del pedido dentro del panel (Seller o Emprendedor). */
  hrefPedido: (id: string) => string
}>

/**
 * S-025: solicitudes de garantía de los productos del negocio, dentro de Pedidos (sin menú nuevo).
 * El backend ya filtra por negocio (`GET /api/garantias/solicitudes`). Sin solicitudes no pinta nada.
 */
export default function GarantiasNegocio({ hrefPedido }: Props) {
  const { t } = useTranslation()
  const { data: garantias = [], error } = useQuery({
    queryKey: QUERY_GARANTIAS_NEGOCIO,
    queryFn: () => garantiaService.listarTodas().then((r) => listaGarantias(r.data)),
    retry: false,
  })

  // 403: miembro del equipo sin rol de dueño; no es un fallo que deba ver.
  if (error) {
    if (isAxiosError(error) && error.response?.status === 403) return null
    return <p className="mb-4 text-sm text-hc-primary-text" role="alert">{t('garantiaSolicitudes.negocio.errorCarga')}</p>
  }
  if (garantias.length === 0) return null

  const abiertas = garantiasAbiertas(garantias)
  return (
    <section className="mb-5 flex flex-col gap-3 md:max-w-[760px]" aria-labelledby="garantias-negocio-titulo" data-testid="garantias-negocio">
      <div className="flex items-end justify-between gap-3">
        <div>
          <h2 id="garantias-negocio-titulo" className="font-display text-[17px] font-bold text-hc-n-900">{t('garantiaSolicitudes.negocio.titulo')}</h2>
          <p className="mt-0.5 text-xs text-hc-muted">{t('garantiaSolicitudes.negocio.subtitulo')}</p>
        </div>
        {abiertas > 0 && (
          <span className="shrink-0 rounded-full bg-hc-warning-bg px-2.5 py-1 text-xs font-semibold text-hc-warning">
            {t('garantiaSolicitudes.negocio.abiertas', { count: abiertas })}
          </span>
        )}
      </div>
      {garantias.map((g) => <TarjetaGarantiaNegocio key={String(g.id)} garantia={g} hrefPedido={hrefPedido} />)}
    </section>
  )
}

function TarjetaGarantiaNegocio({ garantia, hrefPedido }: { garantia: SolicitudGarantiaItem; hrefPedido: Props['hrefPedido'] }) {
  const { t, i18n } = useTranslation()
  const toast = useToast()
  const qc = useQueryClient()
  const actual = estadoGarantia(garantia.estado)
  const [estado, setEstado] = useState<EstadoGarantia>(actual)
  const [nota, setNota] = useState(garantia.notasAdmin ?? '')
  const pedido = etiquetaPedidoGarantia(garantia)
  const idCampo = `garantia-${garantia.id}`

  const guardar = useMutation({
    mutationFn: () => garantiaService.cambiarEstado(garantia.id, estado, nota),
    onSuccess: () => {
      toast({ message: t('garantiaSolicitudes.negocio.guardado'), type: 'success' })
      void qc.invalidateQueries({ queryKey: QUERY_GARANTIAS_NEGOCIO })
    },
    onError: () => toast({ message: t('garantiaSolicitudes.negocio.error'), type: 'error' }),
  })
  const sinCambios = estado === actual && nota.trim() === (garantia.notasAdmin ?? '').trim()

  return (
    <article className="flex flex-col gap-2 rounded-xl border border-hc-border bg-hc-surface p-3.5" data-testid="garantia-negocio">
      <div className="flex items-start justify-between gap-2">
        <p className="min-w-0 text-sm font-semibold text-hc-n-900 [overflow-wrap:anywhere]">{garantia.productoNombre || t('garantiaSolicitudes.productoSinNombre')}</p>
        <span className={`shrink-0 rounded-full px-2.5 py-1 text-xs font-semibold ${CLASE_CHIP_GARANTIA[actual]}`}>
          {t(`garantiaSolicitudes.estado.${actual}`)}
        </span>
      </div>
      <p className="text-xs text-hc-muted">
        {garantia.usuarioNombre ? `${t('garantiaSolicitudes.negocio.cliente', { nombre: garantia.usuarioNombre })} · ` : ''}
        {t('garantiaSolicitudes.enviadaEl', { fecha: fechaCorta(garantia.fechaCreacion, i18n.language) })}
      </p>
      {pedido && garantia.pedidoId != null && (
        <Link to={hrefPedido(String(garantia.pedidoId))} className="self-start -my-2 inline-flex min-h-11 items-center py-2 text-xs font-semibold text-hc-blue-600">
          {t('garantiaSolicitudes.pedido', { numero: pedido })}
        </Link>
      )}
      {garantia.descripcion && <p className="text-sm text-hc-n-900 [overflow-wrap:anywhere]">{garantia.descripcion}</p>}
      <div className="mt-1 flex flex-col gap-2 md:flex-row md:items-end">
        <label className="flex flex-col gap-1 text-xs font-semibold text-hc-n-600 md:w-44" htmlFor={`${idCampo}-estado`}>
          {t('garantiaSolicitudes.negocio.cambiarEstado')}
          <select
            id={`${idCampo}-estado`}
            value={estado}
            onChange={(e) => setEstado(estadoGarantia(e.target.value))}
            className="h-11 rounded-xl border border-hc-n-200 bg-hc-surface px-3 text-base font-normal text-hc-n-900 focus:border-hc-blue-600 md:text-sm"
          >
            {ESTADOS_GARANTIA.map((e) => <option key={e} value={e}>{t(`garantiaSolicitudes.estado.${e}`)}</option>)}
          </select>
        </label>
        <label className="flex flex-1 flex-col gap-1 text-xs font-semibold text-hc-n-600" htmlFor={`${idCampo}-nota`}>
          {t('garantiaSolicitudes.negocio.nota')}
          <input
            id={`${idCampo}-nota`}
            value={nota}
            maxLength={500}
            onChange={(e) => setNota(e.target.value)}
            className="h-11 rounded-xl border border-hc-n-200 bg-hc-surface px-3 text-base font-normal text-hc-n-900 focus:border-hc-blue-600 md:text-sm"
          />
        </label>
        <button
          type="button"
          disabled={sinCambios || guardar.isPending}
          onClick={() => guardar.mutate()}
          className="h-11 rounded-xl bg-hc-primary-boton px-4 text-sm font-semibold text-white hover:bg-hc-primary-boton-hover active:bg-hc-primary-boton-press disabled:opacity-50"
        >
          {t('garantiaSolicitudes.negocio.guardar')}
        </button>
      </div>
    </article>
  )
}
