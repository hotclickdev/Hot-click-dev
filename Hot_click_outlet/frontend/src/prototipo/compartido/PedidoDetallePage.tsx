import { useState, type ReactNode } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import { motion, useReducedMotion } from 'framer-motion'
import { useTranslation } from 'react-i18next'
import { formatoColon } from '@/theme/formatoColon'
import { EncabezadoPagina, Miniatura } from './ui'
import { useSellerPlan, useSellerRuta } from './SellerPlanContext'
import { usePedidosEmprendedor } from '@/prototipo/emprendedor/hooks/usePedidosEmprendedor'
import { usePedidoFueraDeLista } from './usePedidoFueraDeLista'
import { aPedidoSeller, cancelarPedidoVendedorApi, confirmarPagoVendedorApi, despacharPaqueteApi, marcarPedidoEntregadoApi } from './pedidosVendedorApi'
import { entregaEnTienda, mensajeErrorDespacho, puedeCancelar, puedeDespachar, puedeMarcarEntregado } from './estadoPedidoVendedor'
import MarcarEntregadoNegocio from './MarcarEntregadoNegocio'
import ConfirmarAccionPedido from './ConfirmarAccionPedido'
import ConfirmarCancelarPedido from './ConfirmarCancelarPedido'
import { estiloEstadoPedido } from './pedidosListaHelpers'
import { fechaHoraPedido } from './fechaPedidoVendedor'
import CampoGuiaCorreos from './CampoGuiaCorreos'
import PasoSiguientePedido from './PasoSiguientePedido'
import { etapaEntrega, modoEntrega, puedePedirHotclick } from './entregasPasos'
import { entregasPasosActivo } from '@/config/featureFlags'
import { usePuede } from '@/utils/capacidades'
import type { PlanConfig } from './plan'
import type { PedidoMock } from './mock'
import EntradaPagina from './motion/EntradaPagina'
import EstadoVacioConversacional from './motion/EstadoVacioConversacional'
import { EASE_PREMIUM } from './motion/formularioMotionTokens'

/**
 * Detalle de pedido (Figma 127:290 / 126:297) — API real.
 */
export default function PedidoDetallePage() {
  const { id } = useParams()
  const plan = useSellerPlan()
  const ruta = useSellerRuta()
  const navigate = useNavigate()
  const { seller, cargando, error } = usePedidosEmprendedor()
  const [marcando, setMarcando] = useState(false)
  const [errorMarca, setErrorMarca] = useState<string | null>(null)
  const [confirmando, setConfirmando] = useState(false)
  const [guia, setGuia] = useState('')
  const enLista = id ? seller.find((item) => item.id === id) : undefined
  const antiguo = usePedidoFueraDeLista(id, !cargando && !error && !enLista)
  const pedido = enLista ?? (antiguo.pedido ? aPedidoSeller(antiguo.pedido) : undefined)

  async function marcarEnviado() {
    if (!id) return
    setMarcando(true)
    setErrorMarca(null)
    try {
      // Con guía: PUT /pedidos/:id/guia (ENVIADO + seguimiento + correo al cliente); sin guía, solo el cambio de estado.
      await despacharPaqueteApi(id, guia)
      navigate(ruta('pedidos'))
    } catch (err: unknown) {
      console.error('[PedidoDetalle]', err)
      setErrorMarca(mensajeErrorDespacho(err, 'No se pudo marcar el pedido como enviado.'))
    } finally {
      setMarcando(false)
    }
  }

  async function cambiar(accion: (pedidoId: string) => Promise<void>, mensaje: string) {
    if (!id) return
    setMarcando(true)
    setErrorMarca(null)
    try {
      await accion(id)
      navigate(ruta('pedidos'))
    } catch (err: unknown) {
      console.error('[PedidoDetalle]', err)
      setErrorMarca(mensajeErrorDespacho(err, mensaje))
    } finally {
      setMarcando(false)
    }
  }

  const marcarEntregado = () => cambiar(marcarPedidoEntregadoApi, 'No se pudo marcar el pedido como entregado.')
  const confirmarPago = () => cambiar(confirmarPagoVendedorApi, 'No se pudo confirmar el pago.')
  const cancelarPedido = () => cambiar(cancelarPedidoVendedorApi, 'No se pudo cancelar el pedido.')

  function abrirConfirmacion() {
    setErrorMarca(null)
    setConfirmando(true)
  }

  function cancelarConfirmacion() {
    setErrorMarca(null)
    setConfirmando(false)
  }

  if (cargando || antiguo.cargando) {
    return (
      <main className="px-5 py-16">
        <p className="text-sm text-hc-muted">Cargando pedido…</p>
      </main>
    )
  }
  if (error || !pedido) {
    return (
      <main className="px-5 py-16">
        <EstadoVacioConversacional
          titulo={error ? 'No pudimos cargar el pedido' : 'No encontramos ese pedido'}
          mensaje={error ?? 'Puede que el enlace ya no valga. Volvé al listado e intentá de nuevo.'}
          accion={
            <button
              type="button"
              onClick={() => navigate(ruta('pedidos'))}
              className="inline-flex min-h-11 text-sm font-semibold text-hc-accent"
            >
              Volver a pedidos
            </button>
          }
        />
      </main>
    )
  }

  return (
    <main className="px-5 pb-8 pt-[60px] md:px-12 md:py-12 md:pt-12">
      <EntradaPagina>
        <div className="md:hidden">
          <EncabezadoPagina titulo={`Pedido #${pedido.id}`} volverA={ruta('pedidos')} />
        </div>
        <header className="mb-5 hidden md:block">
          <h1 className="font-display text-[28px] font-bold">Pedido #{pedido.id}</h1>
          {plan.id === 'negocioPlus' || pedido.sucursal ? (
            <p className="mt-1 text-sm text-hc-muted">{pedido.sucursal ?? 'Sucursal no asignada'}</p>
          ) : null}
        </header>
        {confirmando && puedeDespachar(pedido.estado) && !entregaEnTienda(pedido.estado, pedido) ? (
          <ConfirmacionEnvio
            pedido={pedido}
            guia={guia}
            onGuia={setGuia}
            errorMarca={errorMarca}
            marcando={marcando}
            onConfirmar={() => void marcarEnviado()}
            onCancelar={cancelarConfirmacion}
          />
        ) : (
          <DetallePedidoContenido
            key={`${pedido.id}-${pedido.estado}`}
            pedido={pedido}
            plan={plan}
            ruta={ruta}
            onConfirmarEnvio={abrirConfirmacion}
            onEntregar={() => void marcarEntregado()}
            onEntregado={() => navigate(ruta('pedidos'))}
            onConfirmarPago={() => void confirmarPago()}
            onCancelar={() => void cancelarPedido()}
            marcando={marcando}
            errorMarca={errorMarca}
          />
        )}
      </EntradaPagina>
    </main>
  )
}

type ConfirmacionProps = {
  pedido: PedidoMock
  guia: string
  onGuia: (valor: string) => void
  errorMarca: string | null
  marcando: boolean
  onConfirmar: () => void
  onCancelar: () => void
}

/** Paso de confirmación del despacho: número de guía de Correos opcional (H-71) y «Sí, confirmar envío». */
export function ConfirmacionEnvio({ pedido, guia, onGuia, errorMarca, marcando, onConfirmar, onCancelar }: ConfirmacionProps) {
  const { t } = useTranslation()
  return (
    <div className="md:max-w-[760px]">
      <div className="rounded-xl border border-hc-border p-4 space-y-3">
        <FilaDato label="Cliente" valor={pedido.cliente} />
        <FilaDato label="Total" valor={formatoColon(pedido.total)} />
      </div>
      {pedido.entregaPropia ? null : (
        <div className="mt-5 flex flex-col gap-2 rounded-xl border border-hc-border p-4">
          <CampoGuiaCorreos guia={guia} onGuia={onGuia} />
        </div>
      )}
      <p className="mt-5 text-[15px] font-semibold text-hc-text">{t('admin.vendedor.pedido.confirmarEnvio')}</p>
      {errorMarca ? <p className="mt-3 text-sm text-hc-danger">{errorMarca}</p> : null}
      <div className="mt-4 flex flex-col gap-2">
        <CtaEnvio variante="primario" disabled={marcando} onClick={onConfirmar}>
          {marcando ? 'Guardando…' : 'Sí, confirmar envío'}
        </CtaEnvio>
        <CtaEnvio variante="contorno" disabled={marcando} onClick={onCancelar}>
          Cancelar
        </CtaEnvio>
      </div>
    </div>
  )
}

export function DetallePedidoContenido({
  pedido,
  plan,
  ruta,
  onConfirmarEnvio,
  onEntregar,
  onEntregado,
  onConfirmarPago,
  onCancelar,
  marcando,
  errorMarca,
}: {
  pedido: PedidoMock
  plan: PlanConfig
  ruta: (segmento?: string) => string
  onConfirmarEnvio: () => void
  onEntregar: () => void
  onEntregado: () => void
  onConfirmarPago: () => void
  onCancelar: () => void
  marcando: boolean
  errorMarca: string | null
}) {
  const { t } = useTranslation()
  const entregar = entregaEnTienda(pedido.estado, pedido)
  const pasos = entregasPasosActivo()
  // El lector del equipo solo mira: sin botones de entrega (el backend responde 403).
  const puedeEditar = usePuede('editar')
  const [porConfirmar, setPorConfirmar] = useState<'pago' | 'entrega' | null>(null)
  const volver = () => setPorConfirmar(null)
  const confirmar = (accion: () => void) => { setPorConfirmar(null); accion() }
  return (
    <>
      {plan.id === 'negocioPlus' ? (
        <p className="mb-2 text-xs text-hc-muted md:hidden">{pedido.sucursal ?? 'Sucursal no asignada'}</p>
      ) : null}
      <span
        className="rounded-full px-3 py-1 text-xs"
        style={estiloEstadoPedido(pedido.estado)}
      >
        {pasos && pedido.estado !== 'Esperando pago' && pedido.estado !== 'Cancelado'
          ? t(`entregas.etapa.${etapaEntrega(pedido)}`)
          : pedido.estado === 'Pendiente' && !entregar ? t('entregas.etapa.porPreparar') : pedido.estado}
      </span>
      <dl className="mt-5 space-y-3 text-sm md:max-w-[760px]">
        <FilaDato label="Cliente" valor={pedido.cliente} />
        {pedido.telefono ? <FilaDato label="Teléfono" valor={pedido.telefono} /> : null}
        {pedido.correo ? <FilaDato label="Correo" valor={pedido.correo} /> : null}
        {plan.id === 'negocioPlus' || pedido.sucursal ? (
          <FilaDato label="Sucursal" valor={pedido.sucursal ?? '—'} />
        ) : null}
        <FilaDato label="Fecha" valor={fechaHoraPedido(pedido.fecha)} />
        {modoEntrega(pedido) === 'retiro'
          ? <FilaDato label={t('retiroTienda.entrega')} valor={t('retiroTienda.titulo')} />
          : <FilaDato label="Dirección" valor={pedido.direccion || '—'} />}
      </dl>
      <hr className="my-4 border-hc-border md:max-w-[760px]" />
      <h2 className="mb-3 font-semibold">Productos</h2>
      <div className="md:max-w-[760px]">
        <ListaItems pedido={pedido} />
        <div className="mt-4 flex justify-between text-base font-bold">
          <span>Total</span>
          <span>{formatoColon(pedido.total)}</span>
        </div>
        {pedido.estado === 'Esperando pago' ? (
          <p role="status" className="mt-6 text-sm text-hc-muted">{t('despacho.esperandoPagoAyuda')}</p>
        ) : null}
        {puedeCancelar(pedido.estado) ? (
          <div className="mt-6 flex flex-col gap-2">
            {errorMarca ? <p role="alert" className="text-sm text-hc-danger">{errorMarca}</p> : null}
            {porConfirmar === 'pago' ? (
              <ConfirmarAccionPedido
                accion="pago"
                monto={pedido.total}
                ocupado={marcando}
                onConfirmar={() => confirmar(onConfirmarPago)}
                onVolver={volver}
              />
            ) : (
              <>
                {pedido.confirmaPago ? (
                  <CtaEnvio variante="primario" disabled={marcando} onClick={() => setPorConfirmar('pago')}>
                    {t('despacho.confirmarPago')}
                  </CtaEnvio>
                ) : null}
                <ConfirmarCancelarPedido onCancelar={onCancelar} guardando={marcando} />
              </>
            )}
          </div>
        ) : null}
        {pasos && puedeEditar ? (
          <div className="mt-6">
            <PasoSiguientePedido
              key={pedido.id}
              pedido={pedido}
              onHecho={onEntregado}
              hrefHotclick={puedePedirHotclick(pedido) ? ruta(`recoleccion?pedido=${encodeURIComponent(pedido.id)}`) : undefined}
            />
          </div>
        ) : null}
        {!pasos && puedeEditar && entregar ? (
          <div className="mt-6">
            {errorMarca ? <p role="alert" className="mb-3 text-sm text-hc-danger">{errorMarca}</p> : null}
            {porConfirmar === 'entrega' ? (
              <ConfirmarAccionPedido
                accion={pedido.pagaAlRetirar ? 'cobro' : 'entrega'}
                monto={pedido.total}
                ocupado={marcando}
                onConfirmar={() => confirmar(onEntregar)}
                onVolver={volver}
              />
            ) : (
              <CtaEnvio variante="primario" disabled={marcando} onClick={() => setPorConfirmar('entrega')}>
                {t('retiroTienda.recibidoPorCliente')}
              </CtaEnvio>
            )}
          </div>
        ) : null}
        {!pasos && puedeEditar && puedeDespachar(pedido.estado) && !entregar ? (
          <div className="mt-6">
            <CtaEnvio variante="primario" onClick={onConfirmarEnvio}>
              {t('despacho.marcar')}
            </CtaEnvio>
          </div>
        ) : null}
        {!pasos && puedeEditar && !entregar && puedeMarcarEntregado(pedido) ? (
          <div className="mt-3">
            <MarcarEntregadoNegocio pedidoId={pedido.id} onListo={onEntregado} />
          </div>
        ) : null}
      </div>
    </>
  )
}

type CtaEnvioProps = Readonly<{
  children: ReactNode
  variante: 'primario' | 'contorno'
  disabled?: boolean
  onClick: () => void
}>

function CtaEnvio({ children, variante, disabled = false, onClick }: CtaEnvioProps) {
  const reduced = useReducedMotion() ?? false
  const estilos =
    variante === 'primario'
      ? 'bg-hc-primary-boton hover:bg-hc-primary-boton-hover active:bg-hc-primary-boton-press text-white disabled:bg-hc-primary-boton-inactivo'
      : 'border border-hc-border bg-hc-surface text-hc-text disabled:opacity-40'
  return (
    <motion.button
      type="button"
      disabled={disabled}
      onClick={onClick}
      className={`flex min-h-11 w-full items-center justify-center rounded-[14px] px-4 py-3 text-sm font-bold disabled:pointer-events-none ${estilos}`}
      whileHover={reduced || disabled ? undefined : { y: -2 }}
      whileTap={reduced || disabled ? undefined : { scale: 0.98 }}
      transition={{ duration: 0.2, ease: EASE_PREMIUM }}
    >
      {children}
    </motion.button>
  )
}

function ListaItems({ pedido }: { pedido: PedidoMock }) {
  return (
    <ul className="space-y-3">
      {pedido.items.map((item) => (
        <li key={item.nombre} className="flex items-center gap-3">
          <Miniatura className="size-12" />
          <div className="flex-1">
            <p className="text-sm">{item.nombre}</p>
            <p className="text-xs text-hc-muted">x{item.cantidad}</p>
          </div>
          <span className="text-sm">{formatoColon(item.precio * item.cantidad)}</span>
        </li>
      ))}
    </ul>
  )
}

function FilaDato({ label, valor }: { label: string; valor: string }) {
  return (
    <div className="flex justify-between">
      <dt className="text-hc-muted">{label}</dt>
      <dd>{valor}</dd>
    </div>
  )
}
