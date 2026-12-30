import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { motion, useReducedMotion } from 'framer-motion'
import EstadoVacioConversacional from '@/prototipo/compartido/motion/EstadoVacioConversacional'
import { ItemListaStagger, ListaStagger } from '@/prototipo/compartido/motion/ListaStagger'
import { EASE_PREMIUM } from '@/prototipo/compartido/motion/formularioMotionTokens'
import { ETIQUETA_ESTADO, type SolicitudRecoleccion } from './recoleccionTipos'
import { formatoTarifa } from './recoleccionHelpers'
import { urlGoogleMaps } from '@/utils/mapaGoogle'
import EnlacesEntrega from './EnlacesEntrega'
import { interpretarDireccionEntrega } from './ubicacionEntrega'

type Props = Readonly<{
  solicitudes: SolicitudRecoleccion[]
  onCancelar?: (id: number) => void
  cancelandoId?: number | null
}>

const CLASE_CTA_PRIMARIO =
  'flex min-h-11 w-full items-center justify-center rounded-[14px] bg-hc-primary-boton hover:bg-hc-primary-boton-hover active:bg-hc-primary-boton-press px-5 py-4 text-[15px] font-bold text-white disabled:bg-hc-primary-boton-inactivo'
const CLASE_CTA_SECUNDARIO =
  'flex min-h-11 w-full items-center justify-center rounded-[14px] border border-hc-border py-3.5 text-[13px] font-medium text-hc-text disabled:opacity-40'
const CLASE_CANCELAR_INICIAL =
  'mt-3 flex min-h-11 w-full items-center justify-center rounded-[14px] border border-hc-primary py-3.5 text-[13px] font-medium text-hc-primary-text disabled:opacity-40'

function EnlaceMapa({ latitud, longitud }: { latitud?: number | null; longitud?: number | null }) {
  if (latitud == null || longitud == null) return null
  return (
    <a
      href={urlGoogleMaps(latitud, longitud)}
      target="_blank"
      rel="noopener noreferrer"
      className="mt-1 inline-block text-xs font-semibold"
      style={{ color: 'var(--hc-link)' }}
    >
      Ver bodega en Google Maps
    </a>
  )
}

function EntregaSolicitud({ direccion }: { direccion: string }) {
  const { t } = useTranslation()
  const { punto, referencias } = interpretarDireccionEntrega(direccion)
  if (!punto) return <p className="text-xs text-hc-muted">Entrega: {direccion}</p>
  return (
    <div className="mt-1 flex flex-col gap-2">
      <p className="text-xs text-hc-muted">{t('admin.recoleccion.entregaPorMapa')}</p>
      {referencias ? <p className="text-xs text-hc-muted">{t('admin.recoleccion.referenciasLista', { texto: referencias })}</p> : null}
      <EnlacesEntrega punto={punto} />
    </div>
  )
}

function resumirDireccion(direccion: string, max = 80): string {
  const texto = direccion.trim()
  if (texto.length <= max) return texto
  return `${texto.slice(0, max)}…`
}

type CancelarProps = Readonly<{
  solicitud: SolicitudRecoleccion
  cancelando: boolean
  confirmando: boolean
  onPedirConfirmacion: () => void
  onConfirmar: () => void
  onVolver: () => void
}>

function AccionesCancelar({
  solicitud,
  cancelando,
  confirmando,
  onPedirConfirmacion,
  onConfirmar,
  onVolver,
}: CancelarProps) {
  const { t } = useTranslation()
  const reduced = useReducedMotion() ?? false
  const tap = reduced || cancelando ? undefined : { scale: 0.98 }
  const hover = reduced || cancelando ? undefined : { y: -2 }

  if (!confirmando) {
    return (
      <motion.button
        type="button"
        disabled={cancelando}
        onClick={onPedirConfirmacion}
        className={CLASE_CANCELAR_INICIAL}
        whileHover={hover}
        whileTap={tap}
        transition={{ duration: 0.2, ease: EASE_PREMIUM }}
      >
        Cancelar solicitud
      </motion.button>
    )
  }

  return (
    <div className="mt-3 rounded-xl border border-hc-border bg-hc-surface-2 p-3">
      <p className="text-sm font-medium text-hc-text">{t('admin.recoleccion.cancelarPregunta')}</p>
      <p className="mt-1 text-xs text-hc-muted">{resumirDireccion(solicitud.direccionRecoleccion)}</p>
      <div className="mt-3 flex flex-col gap-2">
        <motion.button
          type="button"
          disabled={cancelando}
          onClick={onConfirmar}
          className={CLASE_CTA_PRIMARIO}
          whileHover={hover}
          whileTap={tap}
          transition={{ duration: 0.2, ease: EASE_PREMIUM }}
        >
          {cancelando ? t('admin.recoleccion.cancelando') : t('admin.recoleccion.cancelarConfirmar')}
        </motion.button>
        <motion.button
          type="button"
          disabled={cancelando}
          onClick={onVolver}
          className={CLASE_CTA_SECUNDARIO}
          whileHover={hover}
          whileTap={tap}
          transition={{ duration: 0.2, ease: EASE_PREMIUM }}
        >
          {t('admin.recoleccion.volver')}
        </motion.button>
      </div>
    </div>
  )
}

export default function RecoleccionLista({ solicitudes, onCancelar, cancelandoId }: Props) {
  const { t } = useTranslation()
  const [confirmandoId, setConfirmandoId] = useState<number | null>(null)

  useEffect(() => {
    if (confirmandoId === null) return
    const siguePendiente = solicitudes.some((s) => s.id === confirmandoId && s.estado === 'PENDIENTE')
    if (!siguePendiente) setConfirmandoId(null)
  }, [solicitudes, confirmandoId])

  if (solicitudes.length === 0) {
    return (
      <EstadoVacioConversacional
        titulo={t('entregas.hotclick.vacioTitulo')}
        mensaje={t('entregas.hotclick.vacioMensaje')}
      />
    )
  }

  return (
    <ListaStagger className="flex flex-col gap-3">
      {solicitudes.map((s) => (
        <ItemListaStagger key={s.id} className="rounded-xl border border-hc-border bg-hc-surface p-4">
          <div className="flex items-start justify-between gap-2">
            <p className="text-sm font-semibold">{ETIQUETA_ESTADO[s.estado] ?? s.estado}</p>
            <p className="text-sm font-bold text-hc-primary-text">{formatoTarifa(s.tarifaColones)}</p>
          </div>
          {s.estado === 'PENDIENTE' ? (
            <p className="mt-1 text-xs text-hc-muted">{t('entregas.hotclick.pendienteAyuda')}</p>
          ) : null}
          <p className="mt-2 text-xs text-hc-muted">Recolección: {s.direccionRecoleccion}</p>
          {s.bodegaNombre ? <p className="text-xs text-hc-muted">Bodega: {s.bodegaNombre}</p> : null}
          <EnlaceMapa latitud={s.latitud} longitud={s.longitud} />
          <EntregaSolicitud direccion={s.direccionEntrega} />
          {s.notasAdmin ? <p className="mt-2 text-xs">Nota HOTCLICK: {s.notasAdmin}</p> : null}
          {s.estado === 'PENDIENTE' && onCancelar ? (
            <AccionesCancelar
              solicitud={s}
              cancelando={cancelandoId === s.id}
              confirmando={confirmandoId === s.id}
              onPedirConfirmacion={() => setConfirmandoId(s.id)}
              onConfirmar={() => onCancelar(s.id)}
              onVolver={() => setConfirmandoId(null)}
            />
          ) : null}
        </ItemListaStagger>
      ))}
    </ListaStagger>
  )
}
