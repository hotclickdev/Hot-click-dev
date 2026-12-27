import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { MarkdownSpan } from '@/components/ai/aiChat/MarkdownSpan'
import { rutaSeller, type PlanConfig } from '@/prototipo/compartido/plan'
import { prefiereMenosMovimiento } from '@/utils/movimiento'
import type { AccionAsesor } from './asesorSse'
import { cuotaAgotada } from './asesorApi'
import useAsesorStore, { type MensajeAsesor } from './asesorStore'
import { partirRespuesta, siguienteCorte } from './asesorTexto'
import { BOTON_SECUNDARIO, ChipsAsesor, CifrasAsesor } from './piezasAsesor'
import { useAlNavegar } from './useAsesor'

/** Lista blanca (la misma de `AsesorPantallas` en el servidor). «Tienda» es la pantalla unificada `apariencia`. */
const PANTALLAS: Readonly<Record<string, string>> = {
  pos: 'pos', pedidos: 'pedidos', productos: 'productos', 'productos/nuevo': 'productos/nuevo', bodegas: 'bodegas',
  recoleccion: 'recoleccion', encargos: 'encargos', reportes: 'reportes', opciones: 'opciones', tienda: 'apariencia',
  cobro: 'cobro', plan: 'plan', equipo: 'equipo', ayuda: 'ayuda',
}

type Props = { mensaje: MensajeAsesor; plan: PlanConfig; ultimo: boolean }

export default function AsesorMensaje({ mensaje, plan, ultimo }: Props) {
  const { t } = useTranslation()
  if (mensaje.rol === 'user') {
    return (
      <p className="ml-auto max-w-[85%] whitespace-pre-wrap break-words rounded-2xl rounded-br-[4px] bg-hc-blue-50 px-3.5 py-2.5 text-sm text-hc-text">
        <span className="sr-only">{t('asesor.vos')} </span>
        {mensaje.texto}
      </p>
    )
  }
  if (mensaje.tipo === 'error') return <MensajeError mensaje={mensaje} />
  if (mensaje.tipo === 'detenida') return <p className="text-sm text-hc-muted">{t('asesor.detenida')}</p>
  if (mensaje.tipo === 'caso') {
    return (
      <p className="rounded-[14px] border border-hc-border bg-hc-success-bg p-3.5 text-sm text-hc-text">
        {mensaje.texto ? t('asesor.soporte.enviado', { numero: mensaje.texto }) : t('asesor.soporte.enviadoSinNumero')}
      </p>
    )
  }
  return <Respuesta mensaje={mensaje} plan={plan} ultimo={ultimo} />
}

/** Texto visible de una respuesta: aparece por grupos de palabras, o completo si se pide menos movimiento. */
function useEscritura(mensaje: MensajeAsesor, completo: string): string {
  const enviando = useAsesorStore((s) => s.enviando)
  const terminarEscritura = useAsesorStore((s) => s.terminarEscritura)
  const animar = mensaje.escribiendo === true
  const [visto, setVisto] = useState(() => (animar && !prefiereMenosMovimiento() ? 0 : Number.MAX_SAFE_INTEGER))
  const alDia = visto >= completo.length

  useEffect(() => {
    if (!animar) return undefined
    if (alDia) {
      if (!enviando) terminarEscritura(mensaje.id)
      return undefined
    }
    const id = setTimeout(() => setVisto((n) => siguienteCorte(completo, n)), 45)
    return () => clearTimeout(id)
  }, [animar, alDia, enviando, completo, visto, mensaje.id, terminarEscritura])

  return animar ? completo.slice(0, visto) : completo
}

function Respuesta({ mensaje, plan, ultimo }: Props) {
  const { t } = useTranslation()
  const [verTodo, setVerTodo] = useState(false)
  const { corto, hayMas } = partirRespuesta(mensaje.texto)
  const texto = useEscritura(mensaje, verTodo ? mensaje.texto : corto)
  const lista = mensaje.escribiendo !== true

  return (
    <div className="flex max-w-[95%] flex-col gap-3">
      <p className="whitespace-pre-wrap break-words text-sm leading-[21px] text-hc-text">
        <span className="sr-only">{t('asesor.hot')} </span>
        <MarkdownSpan text={texto} />
      </p>
      {hayMas && lista ? (
        <button
          type="button"
          aria-expanded={verTodo}
          onClick={() => setVerTodo((v) => !v)}
          className="min-h-11 self-start text-sm font-semibold text-[var(--hc-link)] underline-offset-2 hover:underline"
        >
          {t(verTodo ? 'asesor.verMenos' : 'asesor.verMas')}
        </button>
      ) : null}
      {mensaje.cifras ? <CifrasAsesor cifras={mensaje.cifras} /> : null}
      {mensaje.acciones ? <BotonesPantalla acciones={mensaje.acciones} plan={plan} /> : null}
      {mensaje.tipo === 'tema' && ultimo && lista ? <ChipsAsesor /> : null}
      {mensaje.tipo === 'normal' && ultimo && lista ? <NoMeAyudo /> : null}
    </div>
  )
}

function BotonesPantalla({ acciones, plan }: { acciones: readonly AccionAsesor[]; plan: PlanConfig }) {
  const alNavegar = useAlNavegar()
  const permitidas = acciones.filter((a) => Object.hasOwn(PANTALLAS, a.pantalla))
  if (permitidas.length === 0) return null
  return (
    <div className="flex flex-wrap gap-2">
      {permitidas.map((a) => (
        <Link key={a.pantalla} to={rutaSeller(plan.basePath, PANTALLAS[a.pantalla])} onClick={alNavegar} className={BOTON_SECUNDARIO}>
          {a.etiqueta}
        </Link>
      ))}
    </div>
  )
}

/** Primer «No me ayudó»: pide más detalle. El segundo seguido ofrece soporte (lo decide el store). */
function NoMeAyudo() {
  const { t } = useTranslation()
  const [marcado, setMarcado] = useState(false)
  const noAyudo = useAsesorStore((s) => s.noAyudo)
  const soporteAbierto = useAsesorStore((s) => s.soporteAbierto)
  if (soporteAbierto) return null
  if (marcado) return <p className="text-[13px] text-hc-muted" role="status">{t('asesor.noAyudoDetalle')}</p>
  return (
    <button
      type="button"
      onClick={() => { setMarcado(true); noAyudo() }}
      className="min-h-11 self-start text-[13px] font-medium text-hc-muted underline underline-offset-2 hover:text-hc-text"
    >
      {t('asesor.noAyudo')}
    </button>
  )
}

function MensajeError({ mensaje }: { mensaje: MensajeAsesor }) {
  const { t } = useTranslation()
  const reintentar = useAsesorStore((s) => s.reintentar)
  const bloqueado = useAsesorStore((s) => s.enviando || cuotaAgotada(s.uso))
  return (
    <div className="flex flex-col items-start gap-3 rounded-[14px] border border-hc-border bg-hc-surface-2 p-3.5">
      <p className="text-sm text-hc-text" role="alert">{mensaje.texto || t(`asesor.error.${mensaje.motivo ?? 'general'}`)}</p>
      <button type="button" className={BOTON_SECUNDARIO} disabled={bloqueado} onClick={() => void reintentar(mensaje.id)}>
        {t('asesor.reintentar')}
      </button>
    </div>
  )
}
