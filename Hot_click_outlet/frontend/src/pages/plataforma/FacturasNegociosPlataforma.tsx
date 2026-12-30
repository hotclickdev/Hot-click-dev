import { useCallback, useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { facturaNegocioService, datosDe, paginaFacturas, type FacturaNegocioAdmin, type PaginaFacturasAdmin } from '@/services/facturaNegocioService'
import { etiquetaEstado, textoPeriodo, tonoEstado } from '@/utils/facturaNegocio'
import { formatPrice } from '@/utils/format'
import FacturasPendientesNegocios from './FacturasPendientesNegocios'
import FacturaObligacionesPlataforma from './FacturaObligacionesPlataforma'
import {
  Aviso, BOTON_PRIMARIO, BOTON_SECUNDARIO, CAMPO, Carga, Chip, Encabezado, FilaSalud, ListaSalud, Metrica, PanelLateral, Resumen,
  TABLA, TABLA_CAJA, TD, TH,
} from './piezas'

const INPUT = CAMPO
const ESTADOS = ['PENDIENTE', 'RECIBIDA', 'ACEPTADA', 'RECHAZADA', 'VENCIDA', 'NO_APLICA'] as const

function mensajeDe(err: unknown, porDefecto: string): string {
  return (err as { response?: { data?: { message?: string } } })?.response?.data?.message ?? porDefecto
}

type Accion = 'aprobar' | 'rechazar' | 'recordar'
const TEXTO_EXITO: Record<Accion, string> = {
  aprobar: 'Factura aprobada.',
  rechazar: 'Factura rechazada. El negocio puede subir otra.',
  recordar: 'Recordatorio enviado.',
}

function Detalle({ f, onCambio }: Readonly<{ f: FacturaNegocioAdmin; onCambio: (f: FacturaNegocioAdmin) => void }>) {
  const [ocupado, setOcupado] = useState(false)
  const [mensaje, setMensaje] = useState<string | null>(null)
  const [motivo, setMotivo] = useState('')

  async function llamar(tipo: Accion) {
    if (tipo === 'aprobar') return facturaNegocioService.aprobar(f.id)
    if (tipo === 'rechazar') return facturaNegocioService.rechazar(f.id, motivo.trim())
    return facturaNegocioService.recordar(f.id)
  }

  async function accion(tipo: Accion) {
    if (tipo === 'rechazar' && motivo.trim().length < 5) {
      setMensaje('Escribí el motivo del rechazo (al menos 5 caracteres).')
      return
    }
    setOcupado(true)
    setMensaje(null)
    try {
      const nueva = datosDe<FacturaNegocioAdmin>(await llamar(tipo))
      if (nueva) onCambio(nueva)
      setMensaje(TEXTO_EXITO[tipo])
    } catch (err) {
      setMensaje(mensajeDe(err, 'No se pudo completar la acción.'))
    } finally {
      setOcupado(false)
    }
  }

  return (
    <section className="flex flex-col gap-3" aria-label="Detalle de la factura">
      <div className="flex flex-wrap items-center gap-2">
        <Chip tono={tonoEstado(f.estado)}>{etiquetaEstado(f.estado)}</Chip>
        <span className="text-sm text-hc-n-600">{textoPeriodo(f.periodoDesde, f.periodoHasta)}</span>
      </div>
      <Resumen>
        <Metrica etiqueta="Debe facturar" valor={formatPrice(f.montoCrc)} />
        <Metrica etiqueta="Total de la factura" valor={f.totalFacturaCrc != null ? formatPrice(f.totalFacturaCrc) : '—'} />
      </Resumen>
      <ListaSalud>
        <FilaSalud nombre="Fecha límite"><Dato>{f.fechaLimite}</Dato></FilaSalud>
        <FilaSalud nombre="IVA"><Dato>{f.totalIvaCrc != null ? formatPrice(f.totalIvaCrc) : '—'}</Dato></FilaSalud>
        <FilaSalud nombre="Clave" detalle={<span className="break-all font-mono text-xs">{f.clave ?? '—'}</span>} />
        <FilaSalud nombre="Respuesta de Hacienda"><Dato>{f.respuestaHacienda ?? (f.tieneRespuestaHacienda ? 'Subida' : 'No subida')}</Dato></FilaSalud>
        <FilaSalud nombre="Mensaje receptor" detalle={f.fechaLimiteMensajeReceptor ? `Plazo ${f.fechaLimiteMensajeReceptor}` : undefined}><Dato>{f.mensajeReceptorEstado ?? '—'}</Dato></FilaSalud>
        <FilaSalud nombre="Recordatorios"><Dato>{String(f.recordatorios)}</Dato></FilaSalud>
        <FilaSalud nombre="Revisada" nivel={f.revisada ? 'ok' : 'apagado'} estado={f.revisada ? 'Sí' : 'No'} />
      </ListaSalud>
      {f.errores.length > 0 && (
        <div>
          <p className="text-[13px] font-semibold text-hc-n-600">Resultado de la validación</p>
          <ul className="mt-1 list-disc space-y-1 rounded-[12px] bg-hc-danger-bg py-2 pl-8 pr-3 text-sm text-hc-primary-text">{f.errores.map((e) => <li key={e}>{e}</li>)}</ul>
        </div>
      )}
      {f.avisos.map((a) => <p key={a} className="text-sm text-hc-n-600">{a}</p>)}
      {f.estado === 'RECIBIDA' && (
        <label className="flex flex-col gap-1 text-[13px] font-semibold text-hc-n-600">
          <span>Motivo si la rechazás</span>
          <input className={INPUT} value={motivo} maxLength={300} onChange={(e) => setMotivo(e.target.value)} />
        </label>
      )}
      <p className="rounded-[10px] bg-hc-warning-bg px-2.5 py-1.5 text-xs text-hc-warning">
        La firma se revisa contra el certificado del XML, no contra la cadena del BCCR: revisá la factura antes de aprobarla.
      </p>
      {mensaje && <output className="block rounded-[10px] bg-hc-blue-50 px-2.5 py-1.5 text-sm text-hc-blue-600">{mensaje}</output>}
      <div className="flex flex-wrap gap-2">
        <button type="button" className={BOTON_PRIMARIO} disabled={ocupado || f.estado !== 'RECIBIDA'} onClick={() => accion('aprobar')}>Aprobar factura</button>
        <button type="button" className={BOTON_SECUNDARIO} disabled={ocupado || f.estado !== 'RECIBIDA'} onClick={() => accion('rechazar')}>Rechazar</button>
        <button type="button" className={BOTON_SECUNDARIO} disabled={ocupado} onClick={() => accion('recordar')}>Recordar</button>
        <Link className={BOTON_SECUNDARIO} to={`/plataforma/negocios/${f.empresaId}`}>Ficha del negocio (enlace de pago)</Link>
      </div>
    </section>
  )
}

function Dato({ children }: { children: string }) {
  return <span className="whitespace-nowrap text-sm font-semibold tabular-nums text-hc-n-900">{children}</span>
}

/** Solo ADMIN: facturas que los negocios le emiten a HotClick por quincena. */
export default function FacturasNegociosPlataforma() {
  const [estado, setEstado] = useState('')
  const [desde, setDesde] = useState('')
  const [pagina, setPagina] = useState(0)
  const [datos, setDatos] = useState<PaginaFacturasAdmin | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [elegida, setElegida] = useState<FacturaNegocioAdmin | null>(null)
  const [generando, setGenerando] = useState(false)

  const cargar = useCallback(() => {
    facturaNegocioService.listar({ estado, desde, page: pagina })
      .then((r) => { setDatos(paginaFacturas(r)); setError(null) })
      .catch((err: unknown) => setError(mensajeDe(err, 'No se pudieron cargar las facturas de negocios.')))
  }, [estado, desde, pagina])

  useEffect(() => { cargar() }, [cargar])

  async function generar() {
    setGenerando(true)
    try {
      await facturaNegocioService.generar()
      cargar()
    } catch (err) {
      setError(mensajeDe(err, 'No se pudo generar la quincena.'))
    } finally {
      setGenerando(false)
    }
  }

  /** Al cerrar el panel el foco vuelve al botón de la fila, aunque se haya abierto tocando la fila. */
  function cerrarDetalle(id: number) {
    setElegida(null)
    requestAnimationFrame(() => document.querySelector<HTMLButtonElement>(`button[data-factura="${id}"]`)?.focus())
  }

  function actualizar(f: FacturaNegocioAdmin) {
    setElegida(f)
    setDatos((d) => d ? { ...d, contenido: d.contenido.map((x) => (x.id === f.id ? f : x)) } : d)
  }

  return (
    <div className="flex flex-col gap-3.5">
      <Encabezado titulo="Facturas de negocios"
        detalle="Cada negocio inscrito y verificado le factura a HotClick sus productos de la quincena, con 7 días de plazo."
        extra={(
          <button type="button" className={BOTON_PRIMARIO} disabled={generando} onClick={generar}>
            {generando ? 'Generando…' : 'Generar quincena cerrada'}
          </button>
        )} />
      {datos && (
        <Resumen etiqueta="Resumen de facturas">
          <Metrica etiqueta="Facturas" valor={String(datos.total)} nota="Con estos filtros" />
          <Metrica etiqueta="Por revisar" valor={String(datos.contenido.filter((f) => f.estado === 'RECIBIDA').length)} nota="En esta página" tono="neutro" />
          <Metrica etiqueta="Pendientes" valor={String(datos.contenido.filter((f) => f.estado === 'PENDIENTE').length)} nota="En esta página" tono="neutro" />
          <Metrica etiqueta="Vencidas o rechazadas" valor={String(datos.contenido.filter((f) => f.estado === 'VENCIDA' || f.estado === 'RECHAZADA').length)} nota="En esta página" tono="neutro" />
        </Resumen>
      )}
      <FacturasPendientesNegocios />
      <FacturaObligacionesPlataforma />
      <h2 className="font-display text-lg font-extrabold text-hc-n-900">Todas las facturas</h2>
      <div className="flex flex-wrap items-end gap-3">
        <label className="flex min-w-40 flex-col gap-1 text-[13px] font-semibold text-hc-n-600">
          <span>Estado</span>
          <select className={INPUT} value={estado} onChange={(e) => { setEstado(e.target.value); setPagina(0) }}>
            <option value="">Todos</option>
            {ESTADOS.map((e) => <option key={e} value={e}>{etiquetaEstado(e)}</option>)}
          </select>
        </label>
        <label className="flex min-w-40 flex-col gap-1 text-[13px] font-semibold text-hc-n-600">
          <span>Quincena (inicio)</span>
          <input type="date" className={INPUT} value={desde} onChange={(e) => { setDesde(e.target.value); setPagina(0) }} />
        </label>
      </div>
      {error && <Aviso>{error}</Aviso>}
      {!datos && !error && <Carga />}
      {datos && (
        <div className="flex flex-col gap-3">
          <div className={TABLA_CAJA}>
          <table className={`${TABLA} min-w-[640px]`}>
            <thead>
              <tr>
                <th scope="col" className={TH}>Negocio</th><th scope="col" className={TH}>Quincena</th><th scope="col" className={`${TH} text-right`}>Monto</th>
                <th scope="col" className={TH}>Límite</th><th scope="col" className={TH}>Estado</th><th scope="col" className={TH}>Revisada</th>
              </tr>
            </thead>
            <tbody>
              {datos.contenido.length === 0 && (
                <tr><td colSpan={6} className="px-3.5 py-6 text-center text-hc-n-600">{estado || desde ? 'No hay facturas con estos filtros.' : 'Todavía no hay facturas.'}</td></tr>
              )}
              {datos.contenido.map((f) => (
                <tr key={f.id} className={`cursor-pointer transition-colors last:[&>td]:border-b-0 hover:bg-hc-blue-50 ${elegida?.id === f.id ? 'bg-hc-blue-50' : ''}`} onClick={() => setElegida(f)}>
                  <td className={TD}><button type="button" data-factura={f.id} className="rounded text-left font-semibold text-hc-blue-600 hover:underline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-hc-blue-600" onClick={(evento) => { evento.stopPropagation(); setElegida(f) }}>{f.nombreNegocio ?? `Negocio ${f.empresaId}`}</button></td>
                  <td className={`${TD} text-hc-n-600`}>{textoPeriodo(f.periodoDesde, f.periodoHasta)}</td>
                  <td className={`${TD} text-right font-semibold tabular-nums`}>{formatPrice(f.montoCrc)}</td>
                  <td className={`${TD} text-hc-n-600`}>{f.fechaLimite}</td>
                  <td className={TD}><Chip tono={tonoEstado(f.estado)}>{etiquetaEstado(f.estado)}</Chip></td>
                  <td className={TD}>{f.revisada ? 'Sí' : 'No'}</td>
                </tr>
              ))}
            </tbody>
          </table>
          </div>
          {datos.totalPaginas > 1 && (
            <div className="flex flex-wrap items-center gap-2 text-sm">
              <button type="button" className={BOTON_SECUNDARIO} disabled={pagina === 0} onClick={() => setPagina((p) => p - 1)}>Anterior</button>
              <span>Página {pagina + 1} de {datos.totalPaginas}</span>
              <button type="button" className={BOTON_SECUNDARIO} disabled={pagina + 1 >= datos.totalPaginas} onClick={() => setPagina((p) => p + 1)}>Siguiente</button>
            </div>
          )}
        </div>
      )}
      {elegida && (
        <PanelLateral titulo={elegida.nombreNegocio ?? `Negocio ${elegida.empresaId}`} detalle="Factura del negocio a HotClick" onCerrar={() => cerrarDetalle(elegida.id)}>
          <Detalle key={elegida.id} f={elegida} onCambio={actualizar} />
        </PanelLateral>
      )}
    </div>
  )
}
