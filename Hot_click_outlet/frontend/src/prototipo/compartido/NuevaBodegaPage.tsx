import { lazy, Suspense, useEffect, useId, useRef, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { Campo, EncabezadoPagina } from './ui'
import { useSellerRuta } from './SellerPlanContext'
import { crearBodegaVendedor } from './bodegasVendedorApi'
import CamposUbicacion, { InterruptorRetiro } from './CamposUbicacion'
import EnvioPropioCampos from './EnvioPropioCampos'
import { ENVIO_PROPIO_INICIAL } from './envioPropioHelpers'
import PhoneField from '@/components/ui/PhoneField'
import { useCuentaVendedor } from '@/prototipo/emprendedor/hooks/useCuentaVendedor'
import { useDivisionTerritorial } from '@/utils/useDivisionTerritorial'
import { obtenerUbicacionActual, type ClaveErrorUbicacion } from './mapaBodegaHelpers'
import {
  ESPERA_NOMINATIM_MS,
  MAX_TEXTO_PEGADO,
  buscarLugar,
  invertirUbicacion,
  puntoDesdeTexto,
  reservarConsultaNominatim,
  urlBuscarEnGoogleMaps,
  type ClaveErrorEntrada,
  type ClaveErrorReverso,
  type ResultadoBusqueda,
} from './mapaEntradaHelpers'
import {
  TELEFONO_OBLIGATORIO,
  erroresFormularioBodega,
  formBodegaInicial,
  mensajeErrorGuardarBodega,
  telefonoSugeridoBodega,
  type FormBodega,
} from './nuevaBodegaHelpers'
import {
  erroresUbicacion,
  type UbicacionDespacho,
} from './ubicacionDespachoHelpers'

const MapaBodega = lazy(() => import('./MapaBodega'))

const CLASE_INPUT =
  'min-h-12 w-full rounded-xl border border-hc-border bg-hc-surface px-3 text-sm text-hc-text'

const CLASE_BOTON =
  'inline-flex min-h-12 items-center justify-center rounded-xl border border-hc-border bg-hc-surface px-4 text-sm font-semibold text-hc-text disabled:opacity-60'

const CLASE_BOTON_PRIMARIO =
  'inline-flex min-h-12 w-full items-center justify-center rounded-xl bg-hc-primary-boton px-4 text-sm font-bold text-white disabled:opacity-60'

type Props = Readonly<{
  volverA: string
  rutaExito?: string
  /** Solo formulario (sin main/encabezado); para shell Emprendedor. */
  soloFormulario?: boolean
}>

/**
 * Alta de bodega en una sola pantalla: nombre y teléfono sugeridos, «Usar mi ubicación»
 * (pin + dirección inversa) y lo opcional plegado en «Más opciones».
 */
export function NuevaBodegaPage({
  volverA,
  rutaExito,
  soloFormulario = false,
}: Props) {
  const { t } = useTranslation()
  const navigate = useNavigate()
  const territorio = useDivisionTerritorial()
  const cuenta = useCuentaVendedor()
  const [form, setForm] = useState<FormBodega>(() => formBodegaInicial(undefined, t('admin.vendedor.bodega.nombreSugerido')))
  const [intento, setIntento] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [guardando, setGuardando] = useState(false)
  const [masOpciones, setMasOpciones] = useState(false)
  const [faseUbicacion, setFaseUbicacion] = useState<'geo' | 'reverso' | null>(null)
  const [errorUbicacionActual, setErrorUbicacionActual] = useState<ClaveErrorUbicacion | ClaveErrorReverso | null>(null)
  const [consulta, setConsulta] = useState('')
  const [buscandoLugar, setBuscandoLugar] = useState(false)
  const [resultados, setResultados] = useState<ResultadoBusqueda[]>([])
  const [errorBusqueda, setErrorBusqueda] = useState<ClaveErrorEntrada | null>(null)
  const [enfriando, setEnfriando] = useState(false)
  const [textoPegado, setTextoPegado] = useState('')
  const [errorEntrada, setErrorEntrada] = useState<ClaveErrorEntrada | null>(null)
  const idBase = useId()
  const idBuscar = `${idBase}-buscar`
  const idPegar = `${idBase}-pegar`
  const idMasOpciones = `${idBase}-mas-opciones`
  const [telefonoEditado, setTelefonoEditado] = useState(false)
  const operacionPin = useRef(0)
  const operacionBusqueda = useRef(0)
  const abortarReverso = useRef<AbortController | null>(null)
  const abortarBusqueda = useRef<AbortController | null>(null)
  const temporizador = useRef<number | undefined>(undefined)
  const destino = rutaExito ?? volverA
  const telefonoSugerido = telefonoEditado ? '' : telefonoSugeridoBodega(cuenta.telefono)
  const formActual: FormBodega = !form.telefono && telefonoSugerido
    ? { ...form, telefono: telefonoSugerido }
    : form

  useEffect(() => () => {
    operacionPin.current += 1
    operacionBusqueda.current += 1
    abortarReverso.current?.abort()
    abortarBusqueda.current?.abort()
    window.clearTimeout(temporizador.current)
  }, [])

  function setCampo(campo: 'nombre' | 'telefono' | 'encargado') {
    return (valor: string) => setForm((prev) => ({ ...prev, [campo]: valor }))
  }

  function cancelarBusqueda() {
    abortarBusqueda.current?.abort()
    abortarBusqueda.current = null
    operacionBusqueda.current += 1
    setBuscandoLugar(false)
    setResultados([])
    setErrorBusqueda(null)
  }

  function cancelarOperacionPin() {
    operacionPin.current += 1
    abortarReverso.current?.abort()
    abortarReverso.current = null
    setFaseUbicacion(null)
  }

  function fijarPinManual(latitud: number, longitud: number) {
    cancelarOperacionPin()
    cancelarBusqueda()
    setErrorEntrada(null)
    setTextoPegado('')
    setErrorUbicacionActual(null)
    setForm((prev) => ({ ...prev, ubicacion: { ...prev.ubicacion, latitud, longitud } }))
  }

  function setUbicacionManual(ubicacion: UbicacionDespacho) {
    cancelarOperacionPin()
    setErrorUbicacionActual(null)
    setForm((prev) => ({ ...prev, ubicacion }))
  }

  async function usarMiUbicacion() {
    if (faseUbicacion) return
    const token = ++operacionPin.current
    abortarReverso.current?.abort()
    abortarReverso.current = null
    cancelarBusqueda()
    setErrorEntrada(null)
    setTextoPegado('')
    setErrorUbicacionActual(null)
    setFaseUbicacion('geo')
    const r = await obtenerUbicacionActual()
    if (token !== operacionPin.current) return
    if ('error' in r) {
      setFaseUbicacion(null)
      setErrorUbicacionActual(r.error)
      return
    }
    setForm((prev) => ({
      ...prev,
      ubicacion: { ...prev.ubicacion, latitud: r.punto.latitud, longitud: r.punto.longitud },
    }))
    if (!reservarConsultaNominatim()) {
      setFaseUbicacion(null)
      setErrorUbicacionActual('reversoLimite')
      return
    }
    setFaseUbicacion('reverso')
    const ctl = new AbortController()
    abortarReverso.current = ctl
    const rev = await invertirUbicacion(
      r.punto.latitud,
      r.punto.longitud,
      undefined,
      ctl.signal,
      territorio.catalogo,
    )
    if (token !== operacionPin.current || ctl.signal.aborted) return
    abortarReverso.current = null
    setFaseUbicacion(null)
    if ('error' in rev) {
      setErrorUbicacionActual(rev.error)
      return
    }
    setForm((prev) => ({
      ...prev,
      ubicacion: {
        ...prev.ubicacion,
        provincia: rev.direccion.provincia,
        canton: rev.direccion.canton,
        distrito: rev.direccion.distrito,
      },
    }))
  }

  async function buscarDireccion() {
    if (consulta.trim().length < 3) {
      setErrorBusqueda('buscarVacio')
      return
    }
    if (!reservarConsultaNominatim()) {
      setErrorBusqueda('buscarLimite')
      return
    }
    setEnfriando(true)
    window.clearTimeout(temporizador.current)
    temporizador.current = window.setTimeout(() => setEnfriando(false), ESPERA_NOMINATIM_MS)
    const token = ++operacionBusqueda.current
    abortarBusqueda.current?.abort()
    const ctl = new AbortController()
    abortarBusqueda.current = ctl
    setErrorBusqueda(null)
    setResultados([])
    setBuscandoLugar(true)
    const r = await buscarLugar(consulta, undefined, ctl.signal)
    if (ctl.signal.aborted || token !== operacionBusqueda.current) return
    setBuscandoLugar(false)
    if ('error' in r) setErrorBusqueda(r.error)
    else setResultados(r.resultados)
  }

  function fijarDesdeTexto() {
    const r = puntoDesdeTexto(textoPegado)
    if ('error' in r) {
      setErrorEntrada(r.error)
      return
    }
    setErrorEntrada(null)
    setTextoPegado('')
    fijarPinManual(r.punto.latitud, r.punto.longitud)
  }

  async function guardar() {
    if (guardando) return
    setIntento(true)
    setError(null)
    const errores = erroresFormularioBodega(formActual)
    if (errores.nombre || errores.telefono || errores.envioPropio || Object.keys(errores.ubicacion).length) {
      if (errores.envioPropio) setMasOpciones(true)
      return
    }
    setGuardando(true)
    try {
      await crearBodegaVendedor(formActual)
      navigate(destino)
    } catch (err: unknown) {
      console.error('[NuevaBodega]', err)
      setError(mensajeErrorGuardarBodega(err))
    } finally {
      setGuardando(false)
    }
  }

  const errores = intento ? erroresFormularioBodega(formActual) : null
  const errorNombre = errores?.nombre ? t('admin.vendedor.bodega.nombreObligatorio') : null
  const errorTelefono = errores?.telefono
    ? errores.telefono === TELEFONO_OBLIGATORIO
      ? t('admin.vendedor.bodega.telefonoObligatorio')
      : t('admin.vendedor.bodega.telefonoInvalido')
    : null
  const textosUbicacion = {
    provincia: t('admin.vendedor.bodega.ubicacionProvinciaRequerida'),
    canton: t('admin.vendedor.bodega.ubicacionCantonRequerido'),
    direccionExacta: t('admin.vendedor.bodega.ubicacionDireccionRequerida'),
    direccionLarga: (maximo: number) => t('admin.vendedor.bodega.ubicacionDireccionLarga', { max: maximo }),
  }
  const erroresUbic = intento ? erroresUbicacion(form.ubicacion, textosUbicacion) : {}
  const errorUbicacionTexto = errorUbicacionActual ? t(`admin.vendedor.bodega.${errorUbicacionActual}`) : null

  const formulario = (
    <div className="flex w-full max-w-[640px] flex-col gap-1">
      <Campo
        etiqueta={t('admin.vendedor.bodega.campoNombre')}
        value={form.nombre}
        onChange={setCampo('nombre')}
        placeholder={t('admin.vendedor.bodega.nombrePlaceholder')}
        errorMensaje={errorNombre}
      />
      <PhoneField
        label={t('admin.vendedor.bodega.campoTelefono')}
        value={formActual.telefono}
        onChange={(valor) => { setTelefonoEditado(true); setCampo('telefono')(valor) }}
        required
        forceDialCode
        error={errorTelefono}
      />

      <section className="mt-2 flex flex-col gap-3 rounded-xl border border-hc-border bg-hc-surface p-4" aria-labelledby={`${idBase}-ubicacion`}>
        <div>
          <h2 id={`${idBase}-ubicacion`} className="text-sm font-semibold text-hc-text">
            {t('admin.vendedor.bodega.camposUbicacionTitulo')}
          </h2>
          <p className="mt-1 text-xs text-hc-muted">{t('admin.vendedor.bodega.ubicacionAyuda')}</p>
        </div>
        <button
          type="button"
          className={CLASE_BOTON_PRIMARIO}
          onClick={() => { void usarMiUbicacion() }}
          disabled={faseUbicacion !== null}
        >
          {t('admin.vendedor.bodega.usarUbicacion')}
        </button>
        {faseUbicacion ? (
          <p className="text-sm text-hc-muted" role="status" aria-live="polite">
            {t(faseUbicacion === 'reverso' ? 'admin.vendedor.bodega.reverseBuscando' : 'admin.vendedor.bodega.geoBuscando')}
          </p>
        ) : null}
        {errorUbicacionTexto ? (
          <p className="text-sm text-hc-danger" role="alert">{errorUbicacionTexto}</p>
        ) : null}
        <CamposUbicacion
          ubicacion={form.ubicacion}
          onChange={setUbicacionManual}
          errores={erroresUbic}
          territorio={territorio}
          mostrarRetiro={false}
        />
        <Suspense fallback={null}>
          <MapaBodega
            latitud={form.ubicacion.latitud ?? null}
            longitud={form.ubicacion.longitud ?? null}
            onCambio={fijarPinManual}
            mostrarControles={false}
          />
        </Suspense>
      </section>

      <section className="mt-3">
        <button
          type="button"
          aria-expanded={masOpciones}
          aria-controls={idMasOpciones}
          onClick={() => setMasOpciones((valor) => !valor)}
          className="flex min-h-12 w-full items-center justify-between rounded-xl border border-hc-border bg-hc-surface px-4 text-sm font-semibold text-hc-text"
        >
          <span>{t('admin.vendedor.bodega.masOpciones')}</span>
          <span aria-hidden>{masOpciones ? '▾' : '▸'}</span>
        </button>
        {masOpciones ? (
          <div id={idMasOpciones} className="mt-2 flex flex-col gap-3">
            <p className="text-xs text-hc-muted">{t('admin.vendedor.bodega.masOpcionesAyuda')}</p>
            <InterruptorRetiro
              activo={form.ubicacion.permiteRetiroCliente}
              onCambiar={(permiteRetiroCliente) => setForm((prev) => ({
                ...prev,
                ubicacion: { ...prev.ubicacion, permiteRetiroCliente },
              }))}
            />
            <EnvioPropioCampos
              valor={form.envioPropio ?? ENVIO_PROPIO_INICIAL}
              onChange={(envioPropio) => setForm((prev) => ({ ...prev, envioPropio }))}
            />
            <Campo
              etiqueta={t('admin.vendedor.bodega.campoEncargado')}
              value={form.encargado}
              onChange={setCampo('encargado')}
              placeholder={t('admin.vendedor.bodega.encargadoPlaceholder')}
            />

            <div className="flex flex-col gap-2 border-t border-hc-border pt-3">
              <h3 className="text-sm font-semibold text-hc-text">{t('admin.vendedor.bodega.buscarTitulo')}</h3>
              <form
                className="flex flex-col gap-2 sm:flex-row sm:items-end"
                onSubmit={(e) => { e.preventDefault(); void buscarDireccion() }}
              >
                <div className="flex-1">
                  <label htmlFor={idBuscar} className="mb-1 block text-xs font-medium text-hc-muted">
                    {t('admin.vendedor.bodega.buscarEtiqueta')}
                  </label>
                  <input
                    id={idBuscar}
                    type="search"
                    className={CLASE_INPUT}
                    value={consulta}
                    maxLength={160}
                    autoComplete="off"
                    placeholder={t('admin.vendedor.bodega.buscarPlaceholder')}
                    onChange={(e) => setConsulta(e.target.value)}
                  />
                </div>
                <button type="submit" className={CLASE_BOTON} disabled={buscandoLugar || enfriando}>
                  {buscandoLugar ? t('admin.vendedor.bodega.buscandoLugar') : t('admin.vendedor.bodega.buscarBoton')}
                </button>
              </form>
              {errorBusqueda ? (
                <p className="text-sm text-hc-danger" role="alert">{t(`admin.vendedor.bodega.${errorBusqueda}`)}</p>
              ) : null}
              {resultados.length ? (
                <ul className="flex flex-col gap-1" aria-label={t('admin.vendedor.bodega.buscarResultados')}>
                  {resultados.map((r) => (
                    <li key={`${r.latitud},${r.longitud},${r.nombre}`}>
                      <button
                        type="button"
                        className="min-h-12 w-full rounded-xl border border-hc-border bg-hc-surface px-3 py-2 text-left text-sm text-hc-text"
                        onClick={() => { setResultados([]); fijarPinManual(r.latitud, r.longitud) }}
                      >
                        {r.nombre}
                      </button>
                    </li>
                  ))}
                </ul>
              ) : null}
              <p className="text-xs text-hc-muted">{t('admin.vendedor.bodega.buscarAtribucion')}</p>

              <a
                href={urlBuscarEnGoogleMaps(consulta)}
                target="_blank"
                rel="noopener noreferrer"
                className={CLASE_BOTON}
              >
                {t('admin.vendedor.bodega.googleBuscar')}
                <span className="sr-only"> {t('admin.vendedor.bodega.googleNuevaPestana')}</span>
              </a>
              <form
                className="flex flex-col gap-2 sm:flex-row sm:items-end"
                onSubmit={(e) => { e.preventDefault(); fijarDesdeTexto() }}
              >
                <div className="flex-1">
                  <label htmlFor={idPegar} className="mb-1 block text-xs font-medium text-hc-muted">
                    {t('admin.vendedor.bodega.pegarEtiqueta')}
                  </label>
                  <input
                    id={idPegar}
                    type="text"
                    className={CLASE_INPUT}
                    value={textoPegado}
                    maxLength={MAX_TEXTO_PEGADO}
                    autoComplete="off"
                    inputMode="url"
                    aria-describedby={`${idPegar}-ayuda`}
                    placeholder={t('admin.vendedor.bodega.pegarPlaceholder')}
                    onChange={(e) => { setTextoPegado(e.target.value); setErrorEntrada(null) }}
                  />
                </div>
                <button type="submit" className={CLASE_BOTON}>{t('admin.vendedor.bodega.pegarBoton')}</button>
              </form>
              <p id={`${idPegar}-ayuda`} className="text-xs text-hc-muted">{t('admin.vendedor.bodega.pegarAyuda')}</p>
              {errorEntrada ? (
                <p className="text-sm text-hc-danger" role="alert">{t(`admin.vendedor.bodega.${errorEntrada}`)}</p>
              ) : null}
            </div>
          </div>
        ) : null}
      </section>

      {error ? <p className="mt-2 text-sm text-hc-danger" role="alert">{error}</p> : null}
      <button
        type="button"
        className={`${CLASE_BOTON_PRIMARIO} mt-3`}
        onClick={() => { void guardar() }}
        disabled={guardando}
      >
        {guardando ? t('admin.vendedor.bodega.guardando') : t('admin.vendedor.bodega.guardarBodega')}
      </button>
    </div>
  )

  if (soloFormulario) return formulario

  return (
    <main className="px-5 pb-8 pt-[60px]">
      <EncabezadoPagina titulo={t('admin.vendedor.bodega.tituloNueva')} volverA={volverA} />
      {formulario}
    </main>
  )
}

/** Default para SellerRoutes: resuelve rutas con useSellerRuta. */
export default function NuevaBodegaSellerPage() {
  const ruta = useSellerRuta()
  return <NuevaBodegaPage volverA={ruta('bodegas')} rutaExito={ruta('bodegas')} />
}
