import { useCallback, useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { facturaPedidoService, tableroObligaciones, type FilaAdminObligacion, type TableroObligaciones } from '@/services/facturaPedidoService'
import { etiquetaEstadoPedido } from '@/utils/facturaPedido'
import { formatPrice } from '@/utils/format'
import { Aviso, BOTON_PRIMARIO, BOTON_SECUNDARIO, CAMPO, Carga, Metrica, Resumen, TABLA, TABLA_CAJA, TD, TH } from './piezas'

const ESTADOS = ['SOLICITADA', 'CUMPLIDA', 'VENCIDA_RECARGO_POR_PAGAR', 'SUSPENDIDA', 'RECARGO_PAGADO', 'ANULADA', 'PENDIENTE_EMISION_HOTCLICK'] as const

function fecha(iso: string | null): string {
  if (!iso) return '—'
  const d = new Date(iso)
  return Number.isNaN(d.getTime()) ? iso : d.toLocaleDateString('es-CR')
}

function Suspendido({ f, onListo }: Readonly<{ f: FilaAdminObligacion; onListo: () => void }>) {
  const [nota, setNota] = useState('')
  const [guardando, setGuardando] = useState(false)
  const marcar = async () => {
    setGuardando(true)
    try { await facturaPedidoService.contactado(f.id, nota); onListo() } finally { setGuardando(false) }
  }
  return (
    <tr className="last:[&>td]:border-b-0">
      <td className={TD}><Link className="font-semibold text-hc-blue-600 hover:underline" to={`/plataforma/negocios/${f.empresaId}`}>{f.negocio ?? `Negocio ${f.empresaId}`}</Link></td>
      <td className={`${TD} text-right tabular-nums`}>{f.diasSuspendido ?? 0}</td>
      <td className={`${TD} text-right tabular-nums`}>{formatPrice(f.recargoCrc ?? 0)}</td>
      <td className={TD}>{f.numeroPedido ?? f.pedidoId}</td>
      <td className={TD}>{f.correo ?? '—'}{f.telefono ? ` · ${f.telefono}` : ''}</td>
      <td className={TD}>
        {f.aContactarEn && <span className="mr-2 text-xs font-semibold text-hc-primary-text">A contactar</span>}
        {f.contactado
          ? <span className="text-hc-n-600">Contactado{f.contactoNota ? `: ${f.contactoNota}` : ''}</span>
          : (
            <span className="flex items-center gap-2">
              <input className={`${CAMPO} min-w-40`} aria-label={`Nota de contacto ${f.numeroPedido ?? f.id}`} placeholder="Nota" value={nota} onChange={(e) => setNota(e.target.value)} />
              <button type="button" className={BOTON_SECUNDARIO} disabled={guardando} onClick={marcar}>Contactado</button>
            </span>
          )}
      </td>
    </tr>
  )
}

/**
 * Solo ADMIN: obligaciones de factura por pedido (regla del recargo diferido). Todo el ciclo es automático; esta
 * pantalla muestra totales, lo que quedó atascado, los negocios suspendidos y el interruptor general.
 */
export default function FacturaObligacionesPlataforma() {
  const [datos, setDatos] = useState<TableroObligaciones | null>(null)
  const [error, setError] = useState(false)
  const [estado, setEstado] = useState('')
  const [cambiando, setCambiando] = useState(false)

  const cargar = useCallback(() => {
    facturaPedidoService.tablero(estado).then((r) => setDatos(tableroObligaciones(r))).catch(() => setError(true))
  }, [estado])
  useEffect(() => { cargar() }, [cargar])

  const alternar = async () => {
    if (!datos) return
    setCambiando(true)
    try { await facturaPedidoService.interruptor(!datos.activo); cargar() } finally { setCambiando(false) }
  }

  if (error) return <Aviso>No se pudieron cargar las facturas de pedidos.</Aviso>
  if (!datos) return <Carga />
  return (
    <section aria-labelledby="titulo-obligaciones" className="flex flex-col gap-3">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2 id="titulo-obligaciones" className="font-display text-lg font-extrabold text-hc-n-900">Facturas de pedidos (recargo por no subirlas)</h2>
          <p className="text-sm text-hc-n-600">Todo es automático: recordatorios, vencimiento a 15 días, enlace de pago, suspensión a 5 días sin pago. Lo único manual es contactar a quien lleva 10 días suspendido.</p>
        </div>
        <button type="button" className={BOTON_PRIMARIO} disabled={cambiando} onClick={alternar} aria-pressed={datos.activo}>
          {datos.activo ? 'Regla encendida: apagar' : 'Regla apagada: encender'}
        </button>
      </div>
      <Resumen etiqueta="Resumen de obligaciones">
        <Metrica etiqueta="Recargo por cobrar" valor={formatPrice(datos.recargoPorCobrarCrc)} nota="Vencidas y suspendidas" tono="neutro" />
        <Metrica etiqueta="Recargo cobrado" valor={formatPrice(datos.recargoCobradoCrc)} nota="Enlaces pagados" tono="neutro" />
        <Metrica etiqueta="Suspendidos" valor={String(datos.suspendidos.length)} nota={`${datos.aContactar} por contactar`} tono={datos.suspendidos.length > 0 ? 'baja' : 'neutro'} />
        <Metrica etiqueta="Atascadas" valor={String(datos.atascadas.length)} nota="Vencidas sin enlace de pago" tono={datos.atascadas.length > 0 ? 'baja' : 'neutro'} />
      </Resumen>
      {datos.atascadas.length > 0 && (
        <Aviso>
          {datos.atascadas.length} obligación(es) vencida(s) todavía sin enlace de pago (ONVO caído, enlaces apagados, otro enlace abierto o monto bajo ₡1.000).
          Se reintenta solo cada día y nadie se suspende mientras no exista el enlace.
        </Aviso>
      )}
      <h3 className="font-display text-base font-bold text-hc-n-900">Negocios suspendidos por factura</h3>
      <div className={TABLA_CAJA}>
        <table className={`${TABLA} min-w-[720px]`}>
          <thead><tr>
            <th scope="col" className={TH}>Negocio</th><th scope="col" className={`${TH} text-right`}>Días suspendido</th>
            <th scope="col" className={`${TH} text-right`}>Monto</th><th scope="col" className={TH}>Pedido</th>
            <th scope="col" className={TH}>Contacto</th><th scope="col" className={TH}>Seguimiento</th>
          </tr></thead>
          <tbody>
            {datos.suspendidos.length === 0 && <tr><td colSpan={6} className="px-3.5 py-6 text-center text-hc-n-600">Ningún negocio está suspendido.</td></tr>}
            {datos.suspendidos.map((f) => <Suspendido key={f.id} f={f} onListo={cargar} />)}
          </tbody>
        </table>
      </div>
      <label className="flex min-w-40 max-w-xs flex-col gap-1 text-[13px] font-semibold text-hc-n-600">
        <span>Estado</span>
        <select className={CAMPO} value={estado} onChange={(e) => setEstado(e.target.value)}>
          <option value="">Todos</option>
          {ESTADOS.map((e) => <option key={e} value={e}>{etiquetaEstadoPedido(e)} ({datos.conteos[e] ?? 0})</option>)}
        </select>
      </label>
      <div className={TABLA_CAJA}>
        <table className={`${TABLA} min-w-[720px]`}>
          <thead><tr>
            <th scope="col" className={TH}>Pedido</th><th scope="col" className={TH}>Negocio</th><th scope="col" className={TH}>Estado</th>
            <th scope="col" className={TH}>Pidió</th><th scope="col" className={TH}>Límite</th><th scope="col" className={`${TH} text-right`}>Recargo</th>
          </tr></thead>
          <tbody>
            {datos.obligaciones.length === 0 && <tr><td colSpan={6} className="px-3.5 py-6 text-center text-hc-n-600">No hay obligaciones con este filtro.</td></tr>}
            {datos.obligaciones.map((f) => (
              <tr key={f.id} className="last:[&>td]:border-b-0">
                <td className={TD}>{f.numeroPedido ?? f.pedidoId}</td>
                <td className={TD}><Link className="text-hc-blue-600 hover:underline" to={`/plataforma/negocios/${f.empresaId}`}>{f.empresaId}</Link></td>
                <td className={TD}>{etiquetaEstadoPedido(f.estado)}</td>
                <td className={TD}>{fecha(f.solicitadaEn)}</td>
                <td className={TD}>{fecha(f.fechaLimite)}</td>
                <td className={`${TD} text-right tabular-nums`}>{f.recargoCrc == null ? '—' : formatPrice(f.recargoCrc)}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </section>
  )
}
