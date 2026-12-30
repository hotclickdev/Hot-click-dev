import { useEffect, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { encargoFotoService, type FiltroEncargos } from '@/services/encargoFotoService'
import { fotosDeSolicitud } from '@/pages/solicitudes/solicitudesHelpers'
import { mensajeErrorApi } from '@/utils/mensajeErrorApi'
import { filasDe, idSeguro, texto, type Fila } from './normalizar'
import { Aviso, BOTON_PRIMARIO, BOTON_SECUNDARIO, CAMPO, Carga, Chip, Segmento, TARJETA, TITULO, type TonoChip } from './piezas'
import { HojaConfirmacion } from './HojaConfirmacion'
import { crearCandado, paginaSegura, pideConfirmacion } from './reglasBandeja'

const FILTROS: FiltroEncargos[] = ['nuevo', 'gestion', 'resuelto', 'todos']
/** Los mismos estados que ya entiende «Mis solicitudes» del comprador. */
const ESTADOS = ['PENDIENTE', 'EN_BUSQUEDA', 'ENCONTRADO', 'NO_ENCONTRADO', 'CANCELADO']
const TONO: Record<string, TonoChip> = { PENDIENTE: 'alerta', EN_BUSQUEDA: 'aviso', ENCONTRADO: 'ok' }
const ETIQUETA = 'block text-[13px] font-semibold text-hc-n-600'

type Resultado = { clave: string; estado: 'listo' | 'error' | 'apagado'; filas: Fila[]; paginas: number }

function codigoHttp(err: unknown): number | undefined {
  return (err as { response?: { status?: number } } | null)?.response?.status
}

/** Bandeja de encargos desde /buscar/foto. Con el interruptor apagado el backend responde 404. */
export default function BandejaEncargos() {
  const { t } = useTranslation()
  const [filtro, setFiltro] = useState<FiltroEncargos>('nuevo')
  const [pagina, setPagina] = useState(0)
  const [carga, setCarga] = useState<Resultado | null>(null)
  const [reintento, setReintento] = useState(0)
  const clave = `${filtro}:${pagina}`

  useEffect(() => {
    let vigente = true
    encargoFotoService.listar(filtro, pagina)
      .then((r) => {
        if (!vigente) return
        const paginas = paginasDe(r.data)
        const segura = paginaSegura(pagina, paginas)
        if (segura !== pagina) {
          setPagina(segura)
          return
        }
        setCarga({ clave, estado: 'listo', filas: filasDe(r.data), paginas })
      })
      // Sin console: el error de axios lleva la petición completa y esta bandeja maneja datos personales.
      .catch((err: unknown) => {
        if (vigente) setCarga({ clave, estado: codigoHttp(err) === 404 ? 'apagado' : 'error', filas: [], paginas: 0 })
      })
    return () => { vigente = false }
  }, [filtro, pagina, clave, reintento])

  const lista = carga?.clave === clave ? carga : null
  if (lista?.estado === 'apagado') return <Aviso>{t('encargoFoto.bandeja.apagado')}</Aviso>

  const reemplazar = (fila: Fila) =>
    setCarga((c) => (c ? { ...c, filas: c.filas.map((f) => (f.id === fila.id ? fila : f)) } : c))

  return (
    <div className="flex flex-col gap-4">
      <Segmento
        etiqueta={t('encargoFoto.bandeja.filtro')}
        opciones={FILTROS.map((id) => ({ id, label: t(`encargoFoto.bandeja.filtros.${id}`) }))}
        valor={filtro}
        onChange={(id) => { setFiltro(id as FiltroEncargos); setPagina(0) }}
      />
      {!lista && <Carga />}
      {lista?.estado === 'error' && (
        <Aviso>
          {t('encargoFoto.bandeja.errorCarga')}
          <button type="button" className={`mt-2 ${BOTON_SECUNDARIO}`} onClick={() => { setCarga(null); setReintento((n) => n + 1) }}>
            {t('common.retry')}
          </button>
        </Aviso>
      )}
      {lista?.estado === 'listo' && lista.filas.length === 0 && <Aviso>{t('encargoFoto.bandeja.vacio')}</Aviso>}
      {lista && lista.filas.length > 0 && (
        <ul className="grid gap-3 lg:grid-cols-2" data-testid="bandeja-encargos">
          {lista.filas.map((fila) => {
            const id = idSeguro(fila)
            return id ? <TarjetaEncargo key={id} id={id} fila={fila} onCambio={reemplazar} /> : null
          })}
        </ul>
      )}
      {lista && lista.paginas > 1 && (
        <nav className="flex items-center gap-3" aria-label={t('encargoFoto.bandeja.paginas')}>
          <button type="button" className={BOTON_SECUNDARIO} disabled={pagina === 0} onClick={() => setPagina((p) => p - 1)}>{t('encargoFoto.bandeja.anterior')}</button>
          <span className="text-sm text-hc-n-600">{t('encargoFoto.bandeja.pagina', { actual: pagina + 1, total: lista.paginas })}</span>
          <button type="button" className={BOTON_SECUNDARIO} disabled={pagina + 1 >= lista.paginas} onClick={() => setPagina((p) => p + 1)}>{t('encargoFoto.bandeja.siguiente')}</button>
        </nav>
      )}
    </div>
  )
}

/** Página de Spring: `totalPages` directo o dentro de `page`, según la versión del serializador. */
function paginasDe(data: unknown): number {
  const raiz = (data && typeof data === 'object' ? data : {}) as { totalPages?: unknown; page?: { totalPages?: unknown } }
  return Number(raiz.totalPages ?? raiz.page?.totalPages) || 0
}

function TarjetaEncargo({ id, fila, onCambio }: { id: string; fila: Fila; onCambio: (fila: Fila) => void }) {
  const { t } = useTranslation()
  const [nota, setNota] = useState(texto(fila.notaInterna))
  const [respuesta, setRespuesta] = useState(texto(fila.respuesta))
  const [ocupado, setOcupado] = useState(false)
  const [error, setError] = useState('')
  const [aviso, setAviso] = useState('')
  const [porConfirmar, setPorConfirmar] = useState<string | null>(null)
  const candado = useRef(crearCandado())

  const estado = texto(fila.estado)
  const negocios = Array.isArray(fila.negocios) ? (fila.negocios as Fila[]) : []
  const porAvisar = negocios.some((n) => n.estado === 'AUTORIZADO')
  const abierto = estado === 'PENDIENTE' || estado === 'EN_BUSQUEDA'
  const foto = fotosDeSolicitud(texto(fila.foto))[0]

  async function correr(accion: () => Promise<string>) {
    if (!candado.current.tomar()) return
    setOcupado(true)
    setError('')
    setAviso('')
    try {
      setAviso(await accion())
    } catch (err) {
      setError(mensajeErrorApi(err, t('encargoFoto.bandeja.errorAccion')))
    } finally {
      candado.current.liberar()
      setOcupado(false)
    }
  }

  const actualizar = (cambio: { estado?: string; notaInterna?: string }) => correr(async () => {
    const r = await encargoFotoService.actualizar(id, cambio)
    onCambio(r.data as Fila)
    return t('encargoFoto.bandeja.guardado')
  })

  const elegirEstado = (nuevo: string) => {
    if (nuevo === estado) return
    if (pideConfirmacion(nuevo)) {
      setPorConfirmar(nuevo)
      return
    }
    void actualizar({ estado: nuevo })
  }

  const confirmarEstado = () => {
    if (!porConfirmar) return
    const nuevo = porConfirmar
    setPorConfirmar(null)
    void actualizar({ estado: nuevo })
  }

  const responder = () => correr(async () => {
    const r = await encargoFotoService.responder(id, respuesta.trim())
    const data = r.data as { encargo: Fila; correoEnviado: boolean }
    onCambio(data.encargo)
    return t(data.correoEnviado ? 'encargoFoto.bandeja.respondidoCorreo' : 'encargoFoto.bandeja.respondidoSinCorreo')
  })

  const avisar = () => correr(async () => {
    const r = await encargoFotoService.avisarNegocios(id)
    const data = r.data as { enviados: number; pendientes: number }
    // Con todos enviados se marca acá; si alguno quedó pendiente, el botón sigue disponible.
    if (data.pendientes === 0) onCambio({ ...fila, negocios: negocios.map((n) => ({ ...n, estado: 'ENVIADO' })) })
    return t('encargoFoto.bandeja.avisados', data)
  })

  return (
    <li className={`${TARJETA} flex min-w-0 flex-col gap-3`}>
      <div className="flex items-start gap-3">
        {foto && (
          <a href={foto} target="_blank" rel="noopener noreferrer" className="shrink-0">
            <img src={foto} alt={t('encargoFoto.bandeja.fotoAlt', { id })} width={72} height={72} className="size-[72px] rounded-[12px] border border-hc-n-200 object-cover" />
          </a>
        )}
        <div className="min-w-0 flex-1">
          <div className="flex flex-wrap items-center gap-2">
            <h2 className={TITULO}>{t('encargoFoto.bandeja.encargo', { id })}</h2>
            <Chip tono={TONO[estado] ?? 'neutro'}>{t(`encargoFoto.bandeja.estados.${estado}`, { defaultValue: estado })}</Chip>
          </div>
          <p className="mt-1 whitespace-pre-line break-words text-sm text-hc-n-900">{texto(fila.descripcion)}</p>
        </div>
      </div>

      <dl className="grid grid-cols-[auto_1fr] gap-x-3 gap-y-1 text-sm">
        <Dato nombre={t('encargoFoto.bandeja.cantidad')} valor={texto(fila.cantidad)} />
        <Dato nombre={t('encargoFoto.bandeja.presupuesto')} valor={texto(fila.presupuesto)} />
        <Dato nombre={t('encargoFoto.bandeja.comprador')} valor={texto(fila.nombre) || t(fila.conCuenta === true ? 'encargoFoto.bandeja.conCuenta' : 'encargoFoto.bandeja.invitado')} />
        <Dato nombre={t('encargoFoto.correo')} valor={texto(fila.correo)} />
        <Dato nombre={t('encargoFoto.telefono')} valor={texto(fila.telefono)} />
      </dl>

      <label className={ETIQUETA}>
        {t('encargoFoto.bandeja.estado')}
        <select className={`mt-1 ${CAMPO}`} value={estado} disabled={ocupado} onChange={(e) => elegirEstado(e.target.value)}>
          {ESTADOS.map((e) => <option key={e} value={e}>{t(`encargoFoto.bandeja.estados.${e}`)}</option>)}
        </select>
      </label>

      <div>
        <label className={ETIQUETA}>
          {t('encargoFoto.bandeja.nota')}
          <textarea className={`mt-1 py-2 ${CAMPO}`} rows={2} maxLength={2000} value={nota} onChange={(e) => setNota(e.target.value)} />
        </label>
        <button type="button" className={`mt-2 ${BOTON_SECUNDARIO}`} disabled={ocupado || nota.trim() === texto(fila.notaInterna)} onClick={() => void actualizar({ notaInterna: nota })}>
          {t('encargoFoto.bandeja.guardarNota')}
        </button>
      </div>

      <div>
        <label className={ETIQUETA}>
          {t('encargoFoto.bandeja.respuesta')}
          <textarea className={`mt-1 py-2 ${CAMPO}`} rows={3} maxLength={1000} value={respuesta} onChange={(e) => setRespuesta(e.target.value)} />
        </label>
        <button type="button" className={`mt-2 ${BOTON_PRIMARIO}`} disabled={ocupado || respuesta.trim() === '' || respuesta.trim() === texto(fila.respuesta)} onClick={() => void responder()}>
          {t('encargoFoto.bandeja.responder')}
        </button>
      </div>

      {negocios.length > 0 && (
        <div className="border-t border-hc-n-200 pt-3">
          <p className="text-[13px] font-semibold text-hc-n-600">{t('encargoFoto.bandeja.negocios')}</p>
          <ul className="mt-2 flex flex-wrap gap-2">
            {negocios.map((n) => (
              <li key={texto(n.slug)}>
                <Chip tono={n.estado === 'ENVIADO' ? 'ok' : 'azul'}>{`${texto(n.nombre)} · ${t(n.estado === 'ENVIADO' ? 'encargoFoto.bandeja.avisado' : 'encargoFoto.bandeja.autorizado')}`}</Chip>
              </li>
            ))}
          </ul>
          {porAvisar && abierto && (
            <button type="button" className={`mt-2 ${BOTON_SECUNDARIO}`} disabled={ocupado} onClick={() => void avisar()}>{t('encargoFoto.bandeja.avisar')}</button>
          )}
        </div>
      )}

      <div aria-live="polite">
        {error && <p className="text-sm text-hc-primary-text">{error}</p>}
        {aviso && <p className="text-sm text-hc-success-text">{aviso}</p>}
      </div>

      {porConfirmar && (
        <HojaConfirmacion
          titulo={t('encargoFoto.bandeja.estado')}
          texto={`${t('encargoFoto.bandeja.encargo', { id })} · ${t(`encargoFoto.bandeja.estados.${porConfirmar}`)}`}
          cta={t('common.confirm')}
          ocupado={ocupado}
          onConfirmar={confirmarEstado}
          onCancelar={() => setPorConfirmar(null)}
        />
      )}
    </li>
  )
}

function Dato({ nombre, valor }: { nombre: string; valor: string }) {
  if (!valor) return null
  return (
    <>
      <dt className="text-hc-n-600">{nombre}</dt>
      <dd className="m-0 min-w-0 break-words font-semibold text-hc-n-900">{valor}</dd>
    </>
  )
}
