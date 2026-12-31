import { useEffect, useState } from 'react'
import { securityService } from '@/services/securityService'
import { adminService } from '@/services/orderService'
import { detalleAlerta, filasDe, idSeguro, ipDeFila, ipValida, texto, tituloAlerta, type Fila } from './normalizar'
import { Aviso, BOTON_PRIMARIO, BOTON_SECUNDARIO, Carga, Chip, Encabezado, MarcoIcono, Metrica, TARJETA } from './piezas'
import { HojaConfirmacion } from './HojaConfirmacion'
import { eventoAcceso } from './textos'
import EstadoSeguridad from './EstadoSeguridad'

type Hoja = { tipo: 'bloquear' } | { tipo: 'quitar'; ip: string } | null

export default function SeguridadPlataforma() {
  const [alertas, setAlertas] = useState<Fila[]>([])
  const [ips, setIps] = useState<Fila[]>([])
  const [fallos, setFallos] = useState<string[]>([])
  const [listo, setListo] = useState(false)
  const [marca, setMarca] = useState(0)
  const [ip, setIp] = useState('')
  const [motivo, setMotivo] = useState('')
  const [error, setError] = useState('')
  const [ocupado, setOcupado] = useState(false)
  const [hoja, setHoja] = useState<Hoja>(null)
  const [idResolviendo, setIdResolviendo] = useState('')
  const [falloResolviendo, setFalloResolviendo] = useState<{ id: string; mensaje: string } | null>(null)

  useEffect(() => {
    let activo = true
    void Promise.allSettled([
      securityService.getAlerts(false),
      securityService.getIpsBloqueadas(),
    ]).then(([a, b]) => {
      if (!activo) return
      const errores: string[] = []
      if (a.status === 'fulfilled') setAlertas(filasDe(a.value.data))
      else errores.push('alertas')
      if (b.status === 'fulfilled') setIps(filasDe(b.value.data))
      else errores.push('bloqueos')
      setFallos(errores)
      setListo(true)
    })
    return () => { activo = false }
  }, [marca])

  async function bloquear() {
    if (!ipValida(ip) || motivo.trim().length < 3) {
      setError('Escribí una IP válida y un motivo.')
      return
    }
    setError('')
    setHoja({ tipo: 'bloquear' })
  }

  function desbloquear(valor: string) {
    if (!ipValida(valor)) {
      setError('Esa IP no se puede quitar.')
      return
    }
    setError('')
    setHoja({ tipo: 'quitar', ip: valor })
  }

  async function confirmarHoja() {
    if (!hoja) return
    setOcupado(true)
    try {
      if (hoja.tipo === 'bloquear') {
        await securityService.bloquearIp(ip.trim(), motivo.trim())
        setIp('')
        setMotivo('')
      } else {
        await securityService.desbloquearIp(hoja.ip)
      }
      setError('')
      setHoja(null)
      setMarca((n) => n + 1)
    } catch (err) {
      console.error(err)
      setHoja(null)
      setError(hoja.tipo === 'bloquear' ? 'No se pudo bloquear la IP.' : 'No se pudo quitar el bloqueo.')
    } finally {
      setOcupado(false)
    }
  }

  async function resolverAlerta(id: string) {
    setIdResolviendo(id)
    setFalloResolviendo(null)
    try {
      await securityService.resolveAlert(id)
      setMarca((n) => n + 1)
    } catch (err) {
      console.error(err)
      setFalloResolviendo({ id, mensaje: 'No se pudo resolver la alerta.' })
    } finally {
      setIdResolviendo('')
    }
  }

  if (!listo) return <Carga />
  return (
    <div className="flex flex-col gap-4">
      <Encabezado titulo="Acceso" detalle="Quién entra a HotClick, qué alerta quedó abierta y qué dirección se bloquea." marca={fallos.includes('alertas') ? '—' : String(alertas.length)} />
      <div className="grid gap-3 sm:grid-cols-2">
        <Metrica icono="seguridad" etiqueta="Alertas abiertas" valor={fallos.includes('alertas') ? '—' : String(alertas.length)} />
        <Metrica icono="moderacion" etiqueta="IPs bloqueadas" valor={fallos.includes('bloqueos') ? '—' : String(ips.length)} />
      </div>
      <EstadoSeguridad />
      {fallos.map((nombre) => (
        <div key={nombre} className="flex items-center justify-between gap-3">
          <Aviso>{`No se pudo cargar ${nombre}.`}</Aviso>
          <button type="button" className={BOTON_SECUNDARIO} onClick={() => setMarca((n) => n + 1)}>Reintentar</button>
        </div>
      ))}
      <div className="grid items-start gap-4 lg:grid-cols-[minmax(0,1fr)_280px]">
      <section className="grid gap-3 sm:grid-cols-2">
        <h2 className="text-sm font-semibold text-hc-n-600 sm:col-span-2">Alertas</h2>
        {alertas.length === 0 && !fallos.includes('alertas') && <div className="sm:col-span-2"><Aviso>Nada pendiente.</Aviso></div>}
        {alertas.map((fila) => {
          const id = idSeguro(fila)
          if (!id) return null
          return (
            <article key={id} className={TARJETA}>
              <div className="flex items-start gap-3">
                <MarcoIcono id="seguridad" />
                <div>
                  <p className="font-semibold">{tituloAlerta(fila)}</p>
                  <p className="mt-1 text-xs text-hc-n-600">{detalleAlerta(fila)}</p>
                  <Chip tono="alerta">Abierta</Chip>
                </div>
              </div>
              <button type="button" className={`${BOTON_SECUNDARIO} mt-3`} disabled={idResolviendo !== ''} onClick={() => void resolverAlerta(id)}>
                Resolver
              </button>
              {falloResolviendo?.id === id && <p role="alert" className="mt-2 text-sm text-hc-primary-text">{falloResolviendo.mensaje}</p>}
            </article>
          )
        })}
      </section>
      <section className={TARJETA}>
        <h2 className="font-display text-[17px] font-bold">Bloquear IP</h2>
        <label htmlFor="ip-bloqueo" className="mt-3 block text-sm font-semibold text-hc-n-600">IP</label>
        <input id="ip-bloqueo" value={ip} onChange={(e) => setIp(e.target.value)} placeholder="IP" className="mt-1 h-12 w-full rounded-xl border border-hc-n-200 bg-hc-surface px-3 text-hc-n-900 focus:border-hc-blue-600 focus:shadow-[0_0_0_3px_var(--color-hc-blue-100)] text-base sm:text-sm" />
        <label htmlFor="motivo-bloqueo" className="mt-2 block text-sm font-semibold text-hc-n-600">Motivo</label>
        <input id="motivo-bloqueo" value={motivo} onChange={(e) => setMotivo(e.target.value)} placeholder="Motivo" className="mt-1 h-12 w-full rounded-xl border border-hc-n-200 bg-hc-surface px-3 text-hc-n-900 focus:border-hc-blue-600 focus:shadow-[0_0_0_3px_var(--color-hc-blue-100)] text-base sm:text-sm" />
        {error && <p role="alert" className="mt-2 text-sm text-hc-primary-text">{error}</p>}
        <button type="button" className={`${BOTON_PRIMARIO} mt-3`} disabled={ocupado} onClick={() => void bloquear()}>Bloquear</button>
        <ul className="mt-4 flex flex-col gap-2">
          {ips.map((fila) => {
            const valor = ipDeFila(fila)
            if (!valor) return null
            return (
              <li key={valor} className="flex items-center justify-between text-sm">
                <span>{valor}</span>
                <button type="button" className="font-semibold text-hc-blue-600" disabled={ocupado} onClick={() => desbloquear(valor)}>
                  Quitar
                </button>
              </li>
            )
          })}
        </ul>
      </section>
      </div>
      <Movimiento />
      <Cuentas />
      <Sospechosas />
      {hoja && (
        <HojaConfirmacion
          titulo={hoja.tipo === 'bloquear' ? 'Bloquear IP' : 'Quitar bloqueo'}
          texto={hoja.tipo === 'bloquear' ? `¿Bloquear ${ip.trim()}? No va a poder entrar mientras esté bloqueada.` : `¿Quitar el bloqueo de ${hoja.ip}? Va a poder volver a entrar.`}
          cta={hoja.tipo === 'bloquear' ? 'Bloquear' : 'Quitar'}
          ocupado={ocupado}
          onConfirmar={() => void confirmarHoja()}
          onCancelar={() => { if (!ocupado) setHoja(null) }}
        />
      )}
    </div>
  )
}

function Movimiento() {
  const [eventos, setEventos] = useState<Fila[]>([])
  const [sesiones, setSesiones] = useState<Fila>({})
  const [fallo, setFallo] = useState('')
  const [falloSesiones, setFalloSesiones] = useState(false)
  const [marcaSesiones, setMarcaSesiones] = useState(0)
  useEffect(() => {
    let activo = true
    void Promise.allSettled([
      securityService.getEvents({ page: 0, size: 12, period: '7d' }),
      securityService.getSesionesActivas(),
    ]).then(([ev, ses]) => {
      if (!activo) return
      if (ev.status === 'fulfilled') {
        setEventos(filasDe(ev.value.data))
        setFallo('')
      } else {
        setFallo('No se pudieron cargar los eventos.')
      }
      if (ses.status === 'fulfilled') {
        // El servidor responde dos conteos, no una lista.
        setSesiones((ses.value.data ?? {}) as Fila)
        setFalloSesiones(false)
      } else {
        setFalloSesiones(true)
      }
    })
    return () => { activo = false }
  }, [marcaSesiones])
  return (
    <div className="flex flex-col gap-3">
      {fallo && (
        <div className="flex items-center justify-between gap-3">
          <Aviso>{fallo}</Aviso>
          <button type="button" className={BOTON_SECUNDARIO} onClick={() => setMarcaSesiones((n) => n + 1)}>Reintentar</button>
        </div>
      )}
      <TablaEventos eventos={eventos} fallo={fallo !== ''} />
      <h2 className="font-display text-[17px] font-bold">Inicios de sesión</h2>
      <p className="text-xs text-hc-n-600">Personas distintas que iniciaron sesión. No indica quién está usando el sistema ahora.</p>
      {falloSesiones ? (
        <div className="flex items-center justify-between gap-3">
          <Aviso>No se pudieron cargar los inicios de sesión.</Aviso>
          <button type="button" className={BOTON_SECUNDARIO} onClick={() => setMarcaSesiones((n) => n + 1)}>Reintentar</button>
        </div>
      ) : (
        <div className="grid gap-3 sm:grid-cols-2">
          <Metrica icono="seguridad" etiqueta="Últimos 30 minutos" valor={texto(sesiones.activas30min, '—')} />
          <Metrica icono="seguridad" etiqueta="Últimas 24 horas" valor={texto(sesiones.activas24h, '—')} />
        </div>
      )}
    </div>
  )
}

function TablaEventos({ eventos, fallo }: { eventos: Fila[]; fallo: boolean }) {
  return (
    <div className="overflow-hidden rounded-[14px] border border-hc-n-200 bg-hc-surface">
      <div className="flex items-center justify-between border-b border-hc-n-200 bg-hc-n-50 px-4 py-3">
        <h2 className="font-display text-[17px] font-bold">Movimiento</h2>
        <Chip tono="azul">{`${eventos.length} eventos`}</Chip>
      </div>
      {eventos.length === 0 && !fallo && <p className="px-4 py-3 text-sm text-hc-n-600">Sin eventos recientes.</p>}
      {eventos.map((fila) => {
        const tipo = texto(fila.eventType, texto(fila.tipo, 'Evento'))
        return (
          <div key={texto(fila.id, texto(fila.message, tipo))} className="grid grid-cols-[minmax(0,9rem)_1fr] items-center gap-2 border-t border-hc-n-200 px-4 py-3">
            <Chip tono={tipo.includes('REJECT') || tipo.includes('FAIL') ? 'alerta' : 'neutro'}>{eventoAcceso(tipo)}</Chip>
            <p className="truncate text-sm text-hc-n-600">{texto(fila.message, texto(fila.descripcion, texto(fila.email, '—')))}</p>
          </div>
        )
      })}
    </div>
  )
}

function Cuentas() {
  const [filas, setFilas] = useState<Fila[]>([])
  const [error, setError] = useState('')
  const [marca, setMarca] = useState(0)
  const [ocupado, setOcupado] = useState(false)
  const [hoja, setHoja] = useState<{ id: string; nombre: string; bloqueada: boolean } | null>(null)
  useEffect(() => {
    let activo = true
    securityService.getUsuarios({ page: 0, size: 20 })
      .then((r) => { if (activo) { setFilas(filasDe(r.data)); setError('') } })
      .catch((err: unknown) => { console.error(err); if (activo) setError('No se pudieron cargar las cuentas.') })
    return () => { activo = false }
  }, [marca])
  async function alternarAhora() {
    if (!hoja) return
    setOcupado(true)
    try {
      if (hoja.bloqueada) await adminService.unblockUser(hoja.id)
      else await adminService.blockUser(hoja.id)
      setError('')
      setHoja(null)
      setMarca((n) => n + 1)
    } catch (err) {
      console.error(err)
      setHoja(null)
      setError(hoja.bloqueada ? 'No se pudo desbloquear la cuenta.' : 'No se pudo bloquear la cuenta.')
    } finally {
      setOcupado(false)
    }
  }
  return (
    <>
      <section className="overflow-hidden rounded-[14px] border border-hc-n-200 bg-hc-surface">
        <div className="border-b border-hc-n-200 bg-hc-n-50 px-4 py-3">
          <h2 className="font-display text-[17px] font-bold">Cuentas</h2>
        </div>
        {error && <div className="p-3"><Aviso>{error}</Aviso></div>}
        {filas.map((fila) => {
          const id = idSeguro(fila)
          if (!id) return null
          const bloqueada = texto(fila.estado).toUpperCase() === 'BLOQUEADO'
          return (
            <article key={id} className="flex items-center justify-between gap-3 border-t border-hc-n-200 px-4 py-3">
              <p className="min-w-0">
                <span className="block font-semibold">{texto(fila.nombre, texto(fila.correo, 'Cuenta'))}</span>
                <span className="block truncate text-xs text-hc-n-600">{texto(fila.correo, '')}</span>
              </p>
              <Chip tono={bloqueada ? 'alerta' : 'neutro'}>{texto(fila.estado) || '—'}</Chip>
              <button type="button" className={BOTON_SECUNDARIO} disabled={ocupado} onClick={() => setHoja({ id, nombre: texto(fila.nombre, texto(fila.correo, 'Cuenta')), bloqueada })}>
                {bloqueada ? 'Desbloquear' : 'Bloquear'}
              </button>
            </article>
          )
        })}
      </section>
      {hoja && (
        <HojaConfirmacion
          titulo={hoja.bloqueada ? 'Desbloquear cuenta' : 'Bloquear cuenta'}
          texto={`¿${hoja.bloqueada ? 'Desbloquear' : 'Bloquear'} ${hoja.nombre}?`}
          cta={hoja.bloqueada ? 'Desbloquear' : 'Bloquear'}
          ocupado={ocupado}
          onConfirmar={() => void alternarAhora()}
          onCancelar={() => { if (!ocupado) setHoja(null) }}
        />
      )}
    </>
  )
}

function Sospechosas() {
  const [filas, setFilas] = useState<Fila[]>([])
  const [fallo, setFallo] = useState(false)
  const [marca, setMarca] = useState(0)
  useEffect(() => {
    let activo = true
    securityService.getIpsSospechosas()
      .then((r) => { if (activo) { setFilas(filasDe(r.data)); setFallo(false) } })
      .catch((err: unknown) => { console.error(err); if (activo) setFallo(true) })
    return () => { activo = false }
  }, [marca])
  return (
    <section className="flex flex-col gap-2">
      <h2 className="text-sm font-semibold text-hc-n-600">IPs sospechosas</h2>
      {fallo ? (
        <div className="flex items-center justify-between gap-3">
          <Aviso>No se pudieron cargar las IPs sospechosas.</Aviso>
          <button type="button" className={BOTON_SECUNDARIO} onClick={() => setMarca((n) => n + 1)}>Reintentar</button>
        </div>
      ) : (
        filas.length === 0 && <Aviso>Ninguna IP sospechosa en las últimas horas.</Aviso>
      )}
      {filas.map((fila) => (
        <p key={ipDeFila(fila) || texto(fila.id, 'ip')} className="text-sm">
          {ipDeFila(fila) || texto(fila.ip, 'IP')} · {texto(fila.motivo, texto(fila.razon, texto(fila.count, '')))}
        </p>
      ))}
    </section>
  )
}
