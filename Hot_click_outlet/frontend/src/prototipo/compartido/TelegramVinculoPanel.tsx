import { useCallback, useEffect, useState, type ReactNode } from 'react'
import { PaperAirplaneIcon } from '@heroicons/react/24/outline'
import { useTranslation } from 'react-i18next'
import { useToast } from '@/components/ui/Toast'
import { telegramService } from '@/services/telegramService'
import { HojaConfirmacion } from '@/pages/plataforma/HojaConfirmacion'
import { Boton } from './ui'
import TelegramQr from './TelegramQr'
import { decidirConsultaEspera, type EsperaVinculo } from './telegramVinculoEspera'
import {
  fechaVinculoCorta,
  mostrarUsername,
  parseEquipoTelegram,
  parseEstadoTelegram,
  parseLinkTelegram,
  type TelegramEstadoUi,
  type TelegramMiembroUi,
} from './telegramVinculoHelpers'

const POLL_MS = 4000

type ConfirmacionTelegram =
  | { tipo: 'desvincular' }
  | { tipo: 'revocar'; usuarioId: string; nombre: string }

/**
 * Vincular el Telegram del negocio al bot de HotClick (API /telegram).
 */
export default function TelegramVinculoPanel() {
  const toast = useToast()
  const [estado, setEstado] = useState<TelegramEstadoUi | null>(null)
  const [espera, setEspera] = useState<EsperaVinculo | null>(null)
  const [enlaceVencido, setEnlaceVencido] = useState(false)
  const [equipo, setEquipo] = useState<TelegramMiembroUi[]>([])
  const [puedeEquipo, setPuedeEquipo] = useState(false)
  const [cargando, setCargando] = useState(true)
  const [errorCarga, setErrorCarga] = useState(false)
  const [generando, setGenerando] = useState(false)
  const [enviando, setEnviando] = useState(false)
  const [confirmacion, setConfirmacion] = useState<ConfirmacionTelegram | null>(null)
  const [visible, setVisible] = useState(() => document.visibilityState === 'visible')

  const cargarEstado = useCallback(async () => {
    try {
      const { data } = await telegramService.estado()
      setEstado(parseEstadoTelegram(data))
      setErrorCarga(false)
    } catch {
      setErrorCarga(true)
    }
  }, [])

  const cargarEquipo = useCallback(async () => {
    try {
      const { data } = await telegramService.equipo()
      setEquipo(parseEquipoTelegram(data))
      setPuedeEquipo(true)
    } catch {
      setPuedeEquipo(false)
      setEquipo([])
    }
  }, [])

  const cargarTodo = useCallback(async () => {
    setCargando(true)
    await cargarEstado()
    await cargarEquipo()
    setCargando(false)
  }, [cargarEstado, cargarEquipo])

  useEffect(() => { void cargarTodo() }, [cargarTodo])

  useEffect(() => {
    const alCambiar = () => { setVisible(document.visibilityState === 'visible') }
    document.addEventListener('visibilitychange', alCambiar)
    return () => document.removeEventListener('visibilitychange', alCambiar)
  }, [])

  useEffect(() => {
    if (!visible || !espera || estado?.vinculado) return
    const decidir = () => decidirConsultaEspera({
      espera,
      vinculado: estado?.vinculado ?? false,
      visible,
      ahora: Date.now(),
      minEsperaMs: POLL_MS,
    })
    const alVencer = () => {
      setEnlaceVencido(true)
      setEspera(null)
    }
    if (decidir() === 'vencido') {
      alVencer()
      return
    }
    let ocupado = false
    let id = 0
    const tick = () => {
      if (ocupado) return
      const decision = decidir()
      if (decision === 'vencido') {
        window.clearInterval(id)
        alVencer()
        return
      }
      if (decision !== 'consultar') return
      ocupado = true
      void cargarEstado().finally(() => { ocupado = false })
    }
    tick()
    id = window.setInterval(tick, POLL_MS)
    return () => window.clearInterval(id)
  }, [visible, espera, estado?.vinculado, cargarEstado])

  useEffect(() => {
    if (estado?.vinculado && espera) {
      setEspera(null)
      void cargarEquipo()
      toast({ message: 'Telegram vinculado a este negocio', type: 'success' })
    }
  }, [estado?.vinculado, espera, cargarEquipo, toast])

  async function conectar() {
    setGenerando(true)
    try {
      const { data } = await telegramService.vincular()
      const parsed = parseLinkTelegram(data)
      if (!parsed) {
        toast({ message: 'No se pudo armar el enlace de Telegram', type: 'error' })
        return
      }
      setEnlaceVencido(false)
      setEspera({ link: parsed, generadaEn: Date.now() })
    } catch {
      toast({ message: 'No se pudo generar el código de vinculación', type: 'error' })
    } finally {
      setGenerando(false)
    }
  }

  async function desconectar() {
    setEnviando(true)
    try {
      await telegramService.desvincular()
      setEspera(null)
      setEnlaceVencido(false)
      toast({ message: 'Telegram desvinculado', type: 'success' })
      await cargarTodo()
    } catch {
      toast({ message: 'No se pudo desvincular', type: 'error' })
    } finally {
      setEnviando(false)
      setConfirmacion(null)
    }
  }

  async function revocar(usuarioId: string) {
    setEnviando(true)
    try {
      await telegramService.revocarMiembro(usuarioId)
      toast({ message: 'Acceso de Telegram revocado', type: 'success' })
      await cargarTodo()
    } catch {
      toast({ message: 'No se pudo revocar el acceso', type: 'error' })
    } finally {
      setEnviando(false)
      setConfirmacion(null)
    }
  }

  if (cargando) {
    return <p className="text-[13px] text-hc-muted">Cargando Telegram…</p>
  }
  if (errorCarga && !estado) {
    return (
      <div role="alert" className="flex flex-col gap-3">
        <p className="text-sm text-hc-muted">No se pudo cargar el estado de Telegram.</p>
        <Boton variante="contorno" onClick={() => { void cargarTodo() }}>Reintentar</Boton>
      </div>
    )
  }

  return (
    <div className="flex flex-col gap-4">
      <p className="rounded-xl bg-[var(--hc-info-bg)] px-4 py-3 text-[13px] leading-5 text-[var(--hc-info)]">
        Vinculá Telegram de este negocio para avisos de ventas, stock y cambios de cuenta de cobro.
      </p>
      {errorCarga && estado ? (
        <p role="status" className="text-[12px] text-hc-warning">No se pudo actualizar el estado de Telegram.</p>
      ) : null}
      <CuerpoEstado
        estado={estado}
        espera={espera}
        enlaceVencido={enlaceVencido}
        generando={generando}
        ocupado={enviando}
        onConectar={conectar}
        onDesconectar={() => { setConfirmacion({ tipo: 'desvincular' }) }}
        onRefrescar={() => { void cargarEstado() }}
      />
      {puedeEquipo && equipo.length > 0 ? (
        <EquipoTelegram miembros={equipo} ocupado={enviando} onRevocar={(id, nombre) => { setConfirmacion({ tipo: 'revocar', usuarioId: id, nombre }) }} />
      ) : null}
      {confirmacion?.tipo === 'desvincular' ? (
        <HojaConfirmacion
          titulo="Desvincular Telegram"
          texto="El negocio dejará de recibir avisos por Telegram hasta que lo vincules de nuevo."
          cta="Desvincular"
          ocupado={enviando}
          onConfirmar={() => { void desconectar() }}
          onCancelar={() => { if (!enviando) setConfirmacion(null) }}
        />
      ) : null}
      {confirmacion?.tipo === 'revocar' ? (
        <HojaConfirmacion
          titulo="Revocar acceso de Telegram"
          texto={`${confirmacion.nombre} dejará de recibir avisos por Telegram.`}
          cta="Revocar"
          ocupado={enviando}
          onConfirmar={() => { void revocar(confirmacion.usuarioId) }}
          onCancelar={() => { if (!enviando) setConfirmacion(null) }}
        />
      ) : null}
    </div>
  )
}

function CuerpoEstado({
  estado,
  espera,
  enlaceVencido,
  generando,
  ocupado,
  onConectar,
  onDesconectar,
  onRefrescar,
}: {
  estado: TelegramEstadoUi | null
  espera: EsperaVinculo | null
  enlaceVencido: boolean
  generando: boolean
  ocupado: boolean
  onConectar: () => void
  onDesconectar: () => void
  onRefrescar: () => void
}) {
  const { t } = useTranslation()
  if (!estado?.configurado) {
    return (
      <Tarjeta titulo="Todavía no está activo">
        <p className="text-[13px] text-hc-muted">
          El bot de Telegram no está habilitado en el servidor. Escribinos si querés activarlo para tu negocio.
        </p>
      </Tarjeta>
    )
  }
  if (estado.vinculado) {
    const fecha = fechaVinculoCorta(estado.fechaVinculacion)
    return (
      <Tarjeta titulo="Cuenta vinculada">
        <p className="text-sm font-semibold text-hc-text">{mostrarUsername(estado.telegramUsername)}</p>
        {fecha ? <p className="mt-1 text-[12px] text-hc-muted">Vinculado el {fecha}</p> : null}
        <div className="mt-4">
          <Boton variante="contorno" onClick={onDesconectar} disabled={ocupado}>Desvincular</Boton>
        </div>
      </Tarjeta>
    )
  }
  const link = espera?.link ?? null
  return (
    <Tarjeta titulo="Conectar Telegram">
      {enlaceVencido && !link ? (
        <p className="mb-3 text-[12px] text-hc-warning">El enlace anterior venció. Generá uno nuevo.</p>
      ) : null}
      {!link ? (
        <Boton onClick={onConectar} disabled={generando}>
          <span className="inline-flex items-center gap-2">
            <PaperAirplaneIcon className="size-4" aria-hidden />
            {generando ? 'Generando…' : 'Vincular este negocio'}
          </span>
        </Boton>
      ) : (
        <div className="flex flex-col gap-4 sm:flex-row sm:items-center">
          <TelegramQr value={link.deepLink} />
          <div className="flex min-w-0 flex-1 flex-col gap-3">
            <p className="text-[13px] text-hc-text">
              Escaneá el QR o abrí el chat. En Telegram tocá <strong>Iniciar</strong> y listo.
            </p>
            <Boton to={link.deepLink}>
              <span className="inline-flex items-center gap-2">
                <PaperAirplaneIcon className="size-4" aria-hidden />
                Abrir en Telegram
              </span>
            </Boton>
            <Boton variante="contorno" onClick={onRefrescar}>{t('admin.vendedor.telegram.yaVincule')}</Boton>
            <p className="text-[12px] text-hc-muted">
              El enlace vence en {link.expiraEnMin} minutos. Si expira, generá uno nuevo.
            </p>
          </div>
        </div>
      )}
    </Tarjeta>
  )
}

function EquipoTelegram({
  miembros,
  ocupado,
  onRevocar,
}: {
  miembros: TelegramMiembroUi[]
  ocupado: boolean
  onRevocar: (id: string, nombre: string) => void
}) {
  return (
    <Tarjeta titulo="Equipo con Telegram">
      <ul className="flex flex-col">
        {miembros.map((m) => (
          <li key={m.usuarioId} className="flex items-center gap-3 border-b border-hc-border py-3 last:border-0">
            <div className="min-w-0 flex-1">
              <p id={`telegram-miembro-${m.usuarioId}`} className="text-sm font-medium text-hc-text">{m.nombre}</p>
              <p className="text-[12px] text-hc-muted">{m.detalle}</p>
            </div>
            <button
              type="button"
              id={`telegram-revocar-${m.usuarioId}`}
              aria-labelledby={`telegram-miembro-${m.usuarioId} telegram-revocar-${m.usuarioId}`}
              className="min-h-11 shrink-0 text-[13px] font-medium text-hc-danger disabled:opacity-50"
              disabled={ocupado}
              onClick={() => onRevocar(m.usuarioId, m.nombre)}
            >
              Revocar
            </button>
          </li>
        ))}
      </ul>
    </Tarjeta>
  )
}

function Tarjeta({ titulo, children }: { titulo: string; children: ReactNode }) {
  return (
    <section className="rounded-xl border border-hc-border bg-hc-surface p-4">
      <h2 className="mb-3 text-[15px] font-semibold text-hc-text">{titulo}</h2>
      {children}
    </section>
  )
}
