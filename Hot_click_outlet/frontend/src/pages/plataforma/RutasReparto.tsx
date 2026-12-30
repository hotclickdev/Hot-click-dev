import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { orderService } from '@/services/orderService'
import { formatPrice } from '@/utils/format'
import {
  accionEfectivo, esDespachable, esEnvioNormal, esYaConfirmado, estadoRuta, ordenarParadas, rutasRepartoService,
  type ParadaAdmin, type RutaAdmin, type RutaCreada,
} from '@/features/repartidor/rutasReparto'
import { AvisosNegocio } from './AvisosNegocio'
import { HojaConfirmacion } from './HojaConfirmacion'
import { confirmacionRevocar, intentarCopiar, sePuedeCrear, sonVacios, type Cargas } from './rutasRepartoVista'
import { filasDe, texto, type Fila } from './normalizar'
import { Aviso, BOTON_PRIMARIO, BOTON_SECUNDARIO, CAMPO, Carga, Chip, Encabezado, TARJETA, TITULO, type TonoChip } from './piezas'

const TONO_RESULTADO: Record<string, TonoChip> = { PENDIENTE: 'neutro', ENTREGADO: 'ok', NO_ENTREGADO: 'alerta' }

/** Rutas de reparto: el admin arma la ruta con pedidos de Envío Normal y le manda el enlace al repartidor. */
export default function RutasReparto() {
  const { t } = useTranslation()
  const [pedidos, setPedidos] = useState<Fila[]>([])
  const [rutas, setRutas] = useState<RutaAdmin[]>([])
  const [cargado, setCargado] = useState<Cargas>({ pedidos: false, rutas: false })
  const [iniciado, setIniciado] = useState(false)
  const [error, setError] = useState(false)
  const [marca, setMarca] = useState(0)
  const marcaViva = useRef(0)
  const pantallaViva = useRef(true)

  useEffect(() => () => { pantallaViva.current = false }, [])

  useEffect(() => {
    const miMarca = marca
    void Promise.allSettled([orderService.getAll(), rutasRepartoService.listar()]).then(([ped, rut]) => {
      // Respuesta vieja (de otra recarga o con la pantalla cerrada): se descarta, no pisa lo que se ve.
      if (!pantallaViva.current || marcaViva.current !== miMarca) return
      const pedidosBien = ped.status === 'fulfilled'
      const rutasBien = rut.status === 'fulfilled'
      if (ped.status === 'fulfilled') setPedidos(filasDe(ped.value.data))
      if (rut.status === 'fulfilled') setRutas(Array.isArray(rut.value) ? rut.value : [])
      setCargado((c) => ({ pedidos: c.pedidos || pedidosBien, rutas: c.rutas || rutasBien }))
      setError(!pedidosBien || !rutasBien)
      setIniciado(true)
    })
  }, [marca])

  const recargar = useCallback(() => {
    marcaViva.current += 1
    setMarca(marcaViva.current)
  }, [])

  const enRuta = useMemo(() => new Set(rutas.filter((r) => estadoRuta(r) === 'activa')
    .flatMap((r) => r.paradas.filter((p) => p.resultado === 'PENDIENTE').map((p) => p.pedidoId))), [rutas])
  const candidatos = useMemo(() => pedidos.filter((p) =>
    esEnvioNormal(p.metodoEnvio) && esDespachable(p.estado) && !enRuta.has(Number(p.id))), [pedidos, enRuta])
  const vacios = sonVacios(cargado, pedidos.length > 0, rutas.length > 0)

  return (
    <div className="flex flex-col gap-4">
      <Encabezado titulo={t('rutasRepartoAdmin.titulo')} detalle={t('rutasRepartoAdmin.detalle')} />
      {!iniciado ? <Carga /> : (
        <>
      {error && (
        <Aviso>
          {t('rutasRepartoAdmin.errorCarga')}{' '}
          <button type="button" className="font-semibold underline" onClick={recargar}>{t('common.retry')}</button>
        </Aviso>
      )}
      <NuevaRuta candidatos={candidatos} alCrear={recargar} puedeCrear={sePuedeCrear(cargado)} pedidosCargado={cargado.pedidos} />
      <section className="flex flex-col gap-3">
        <h2 className="font-display text-[17px] font-bold">{t('rutasRepartoAdmin.listaTitulo')}</h2>
        {vacios.sinRutas && <p className="text-sm text-hc-n-600">{t('rutasRepartoAdmin.sinRutas')}</p>}
        {rutas.map((r) => <RutaTarjeta key={r.id} ruta={r} alRevocar={recargar} alConfirmarEfectivo={recargar} />)}
      </section>
        </>
      )}
    </div>
  )
}

function NuevaRuta({ candidatos, alCrear, puedeCrear, pedidosCargado }: Readonly<{
  candidatos: Fila[]; alCrear: () => void; puedeCrear: boolean; pedidosCargado: boolean
}>) {
  const { t } = useTranslation()
  const [nombre, setNombre] = useState('')
  const [telefono, setTelefono] = useState('')
  const [elegidos, setElegidos] = useState<number[]>([])
  const [error, setError] = useState('')
  const [enviando, setEnviando] = useState(false)
  const [creada, setCreada] = useState<RutaCreada | null>(null)
  const [copiado, setCopiado] = useState(false)
  const enviandoRef = useRef(false)
  const urlRef = useRef<HTMLParagraphElement>(null)

  function alternar(id: number) {
    setElegidos((lista) => (lista.includes(id) ? lista.filter((x) => x !== id) : [...lista, id]))
  }

  async function crear() {
    if (enviandoRef.current) return
    setError('')
    if (!nombre.trim() || telefono.replace(/\D/g, '').length < 8) { setError(t('rutasRepartoAdmin.errorDatos')); return }
    if (elegidos.length === 0) { setError(t('rutasRepartoAdmin.errorPedidos')); return }
    enviandoRef.current = true
    setEnviando(true)
    try {
      const r = await rutasRepartoService.crear(nombre.trim(), telefono.trim(), elegidos)
      setCreada(r)
      setCopiado(false)
      setNombre('')
      setTelefono('')
      setElegidos([])
      alCrear()
    } catch {
      setError(t('rutasRepartoAdmin.errorCrear'))
    } finally {
      enviandoRef.current = false
      setEnviando(false)
    }
  }

  async function copiar() {
    if (!creada) return
    const resultado = await intentarCopiar(creada.url, navigator.clipboard)
    if (resultado === 'ok') { setCopiado(true); return }
    // Sin portapapeles o copiado rechazado: se selecciona el texto para copiarlo a mano, sin decir «Copiado».
    setCopiado(false)
    const nodo = urlRef.current
    if (nodo && typeof document.createRange === 'function') {
      const rango = document.createRange()
      rango.selectNodeContents(nodo)
      window.getSelection()?.removeAllRanges()
      window.getSelection()?.addRange(rango)
    }
  }

  return (
    <section className={TARJETA}>
      <h2 className={TITULO}>{t('rutasRepartoAdmin.nuevaTitulo')}</h2>
      <p className="mt-1 text-sm text-hc-n-600">{t('rutasRepartoAdmin.nuevaDetalle')}</p>
      <div className="mt-3 grid gap-3 sm:grid-cols-2">
        <label className="text-xs font-semibold text-hc-n-600">
          {t('rutasRepartoAdmin.nombre')}
          <input className={`${CAMPO} mt-1`} value={nombre} maxLength={80} onChange={(e) => setNombre(e.target.value)} />
        </label>
        <label className="text-xs font-semibold text-hc-n-600">
          {t('rutasRepartoAdmin.telefono')}
          <input className={`${CAMPO} mt-1`} value={telefono} maxLength={20} inputMode="tel" onChange={(e) => setTelefono(e.target.value)} />
        </label>
      </div>
      <h3 className="mt-4 text-sm font-semibold">{t('rutasRepartoAdmin.pedidos', { count: elegidos.length })}</h3>
      {pedidosCargado && candidatos.length === 0 ? (
        <p className="mt-1 text-sm text-hc-n-600">{t('rutasRepartoAdmin.sinPedidos')}</p>
      ) : (
        <ul className="mt-2 flex flex-col gap-2">
          {candidatos.map((p) => {
            const id = Number(p.id)
            return (
              <li key={id}>
                <label className="flex min-h-11 items-center gap-3 rounded-[12px] border border-hc-n-200 px-3 py-2 text-sm">
                  <input type="checkbox" className="size-5" checked={elegidos.includes(id)} onChange={() => alternar(id)} />
                  <span className="flex-1">
                    <span className="font-semibold">#{texto(p.numeroPedido, String(id))}</span>
                    {' · '}{texto(p.nombreCliente, '—')}
                  </span>
                  <span className="whitespace-nowrap text-hc-n-600">{formatPrice(texto(p.total, '0'))}</span>
                </label>
              </li>
            )
          })}
        </ul>
      )}
      {error && <p role="alert" className="mt-2 text-sm text-hc-primary-text">{error}</p>}
      <button type="button" className={`${BOTON_PRIMARIO} mt-3 w-full sm:w-auto`} disabled={enviando || !puedeCrear} onClick={() => void crear()}>
        {t('rutasRepartoAdmin.crear')}
      </button>
      {creada && (
        <div className="mt-4 rounded-[12px] bg-hc-blue-50 p-3">
          <p className="text-sm font-semibold">{t('rutasRepartoAdmin.creada')}</p>
          <p ref={urlRef} aria-live="polite" className="mt-1 break-all text-xs text-hc-n-600">{creada.url}</p>
          <p className="mt-1 text-xs text-hc-n-600">{t('rutasRepartoAdmin.unaVez')}</p>
          <div className="mt-2 flex flex-wrap gap-2">
            <a className={BOTON_PRIMARIO} href={creada.whatsappUrl} target="_blank" rel="noopener noreferrer">{t('rutasRepartoAdmin.enviarWhatsapp')}</a>
            <button type="button" className={BOTON_SECUNDARIO} onClick={() => void copiar()}>
              {copiado ? t('rutasRepartoAdmin.copiado') : t('rutasRepartoAdmin.copiar')}
            </button>
          </div>
        </div>
      )}
    </section>
  )
}

function RutaTarjeta({ ruta, alRevocar, alConfirmarEfectivo }: Readonly<{
  ruta: RutaAdmin; alRevocar: () => void; alConfirmarEfectivo: () => void
}>) {
  const { t } = useTranslation()
  const [error, setError] = useState('')
  const [pedirConfirmacion, setPedirConfirmacion] = useState(false)
  const [revocando, setRevocando] = useState(false)
  const revocandoRef = useRef(false)
  const pantallaViva = useRef(true)
  const estado = estadoRuta(ruta)
  const activa = estado === 'activa'

  useEffect(() => () => { pantallaViva.current = false }, [])

  async function revocar() {
    if (revocandoRef.current) return
    setError('')
    revocandoRef.current = true
    setRevocando(true)
    try {
      await rutasRepartoService.revocar(ruta.id)
      if (pantallaViva.current) { setPedirConfirmacion(false); alRevocar() }
    } catch {
      if (pantallaViva.current) setError(t('rutasRepartoAdmin.errorRevocar'))
    } finally {
      revocandoRef.current = false
      setRevocando(false)
    }
  }

  return (
    <article className={TARJETA}>
      <div className="flex flex-wrap items-start justify-between gap-2">
        <div>
          <p className={TITULO}>{ruta.nombreRepartidor}</p>
          <p className="text-xs text-hc-n-600">{ruta.telefonoWhatsapp}</p>
        </div>
        <Chip tono={activa ? 'azul' : 'neutro'}>{t(`rutasRepartoAdmin.estado.${estado}`)}</Chip>
      </div>
      <ul className="mt-3 flex flex-col gap-1.5">
        {ordenarParadas(ruta.paradas).map((p) => (
          <li key={p.pedidoId} className="flex flex-wrap items-center justify-between gap-2 border-t border-hc-n-200 pt-1.5 text-sm">
            <span>{p.orden}. #{p.numeroPedido ?? p.pedidoId}</span>
            <span className="flex items-center gap-2">
              {p.efectivoReportado != null && <span className="text-xs text-hc-n-600">{t('rutasRepartoAdmin.efectivo', { monto: formatPrice(p.efectivoReportado) })}</span>}
              <Chip tono={TONO_RESULTADO[p.resultado] ?? 'neutro'}>{t(`repartidorRuta.resultado.${p.resultado}`)}</Chip>
            </span>
            {p.motivo && <span className="w-full text-xs text-hc-n-600">{p.motivo}</span>}
            <EfectivoParada parada={p} alConfirmar={alConfirmarEfectivo} />
          </li>
        ))}
      </ul>
      {activa && <AvisosNegocio rutaId={ruta.id} />}
      {error && <p role="alert" className="mt-2 text-sm text-hc-primary-text">{error}</p>}
      {activa && (
        <button type="button" className={`${BOTON_SECUNDARIO} mt-3`} disabled={revocando} onClick={() => setPedirConfirmacion(true)}>
          {t('rutasRepartoAdmin.revocar')}
        </button>
      )}
      {activa && pedirConfirmacion && (
        <HojaConfirmacion
          {...confirmacionRevocar(ruta.nombreRepartidor, t)}
          ocupado={revocando}
          onCancelar={() => setPedirConfirmacion(false)}
          onConfirmar={() => void revocar()}
        />
      )}
    </article>
  )
}

/** S-043: botón para confirmar el efectivo de una parada entregada; con efectivo ya confirmado muestra la etiqueta. */
export function EfectivoParada({ parada, alConfirmar }: Readonly<{ parada: ParadaAdmin; alConfirmar: () => void }>) {
  const { t } = useTranslation()
  const [enviando, setEnviando] = useState(false)
  const [error, setError] = useState('')
  const accion = accionEfectivo(parada)
  if (accion === null) return null
  if (accion === 'confirmado') {
    return <span className="w-full"><Chip tono="ok">{t('rutasRepartoAdmin.confirmarEfectivo.confirmado')}</Chip></span>
  }

  async function confirmar() {
    setError('')
    setEnviando(true)
    try {
      await rutasRepartoService.confirmarEfectivo(parada.pedidoId)
      alConfirmar()
    } catch (e) {
      if (esYaConfirmado(e)) alConfirmar()
      else setError(t('rutasRepartoAdmin.confirmarEfectivo.error'))
    } finally {
      setEnviando(false)
    }
  }

  return (
    <div className="flex w-full flex-col gap-1 pt-1">
      <button type="button" className={`${BOTON_PRIMARIO} w-full sm:w-auto sm:self-start`} disabled={enviando} onClick={() => void confirmar()}>
        {enviando ? t('rutasRepartoAdmin.confirmarEfectivo.enviando') : t('rutasRepartoAdmin.confirmarEfectivo.boton')}
      </button>
      <p className="text-xs text-hc-n-600">{t('rutasRepartoAdmin.confirmarEfectivo.ayuda')}</p>
      {error && <p role="alert" className="text-xs text-hc-primary-text">{error}</p>}
    </div>
  )
}
