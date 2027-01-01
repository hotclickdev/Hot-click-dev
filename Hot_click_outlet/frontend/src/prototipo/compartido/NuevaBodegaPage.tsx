import { lazy, Suspense, useEffect, useId, useRef, useState } from 'react'
import { Navigate, useNavigate } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { usePuede } from '@/utils/capacidades'
import { Boton, Campo, EncabezadoPagina } from './ui'
import { useSellerRuta } from './SellerPlanContext'
import { crearBodegaVendedor } from './bodegasVendedorApi'
import CamposUbicacion, { InterruptorRetiro } from './CamposUbicacion'
import EnvioPropioCampos from './EnvioPropioCampos'
import { ENVIO_PROPIO_INICIAL } from './envioPropioHelpers'
import PhoneField from '@/components/ui/PhoneField'
import type { OrigenPunto } from './MapaBodega'
import { centroProvincia } from './mapaBodegaHelpers'
import { buscarLugar, consultaCentroDivision, esperarTurnoNominatim } from './mapaEntradaHelpers'
import {
  FORM_BODEGA_INICIAL, camposFaltantesAltaBodega, claveErrorGuardarBodega, conSugerencias, erroresAltaBodega,
  mensajeErrorGuardarBodega, nombreBodegaRepetido, soloCompletaDivision,
  type CampoFaltanteAltaBodega, type ErroresAltaBodega, type FormBodega,
} from './nuevaBodegaHelpers'
import { cargarSugerenciasBodega } from './sugerenciasBodega'
import type { UbicacionDespacho } from './ubicacionDespachoHelpers'
import { useDireccionDePunto } from './useDireccionDePunto'

const MapaBodega = lazy(() => import('./MapaBodega'))

const SIN_ERRORES: ErroresAltaBodega = {}

type Props = Readonly<{
  volverA: string
  rutaExito?: string
  /** Solo el formulario (sin main/encabezado); para shell Emprendedor. */
  soloFormulario?: boolean
}>

function mismaDivision(a: UbicacionDespacho, b: UbicacionDespacho): boolean {
  return a.provincia === b.provincia && a.canton === b.canton && (a.distrito ?? '') === (b.distrito ?? '')
}

/**
 * Alta de bodega en una sola pantalla (campos de Figma 78:325). «Usar mi ubicación» marca el pin y completa
 * provincia, cantón y distrito; lo opcional queda en «Más opciones».
 */
export function NuevaBodegaPage({
  volverA,
  rutaExito,
  soloFormulario = false,
}: Props) {
  const { t } = useTranslation()
  const navigate = useNavigate()
  const [form, setForm] = useState<FormBodega>(FORM_BODEGA_INICIAL)
  const [intentos, setIntentos] = useState(0)
  const [masOpciones, setMasOpciones] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [guardando, setGuardando] = useState(false)
  const puedeEditar = usePuede('editar')
  const [centroMapa, setCentroMapa] = useState<readonly [number, number] | null>(null)
  const [avisoPinDivision, setAvisoPinDivision] = useState(false)
  const [nombresExistentes, setNombresExistentes] = useState<string[]>([])
  const formulario = useRef<HTMLDivElement>(null)
  /** El usuario eligió provincia, cantón o distrito a mano: mover el pin ya no los cambia. */
  const divisionManual = useRef(false)
  const operacionCentro = useRef(0)
  const abortarCentro = useRef<AbortController | null>(null)
  const idTitulo = useId()
  const idOpciones = useId()
  const direccion = useDireccionDePunto((encontrada) => {
    setForm((prev) => ({ ...prev, ubicacion: { ...prev.ubicacion, ...encontrada } }))
  })
  const errores = intentos > 0 ? erroresAltaBodega(form) : SIN_ERRORES
  const faltantes = camposFaltantesAltaBodega(form)
  const etiquetaFaltante: Record<CampoFaltanteAltaBodega, string> = {
    nombre: t('admin.vendedor.bodega.nombre'),
    telefono: t('admin.vendedor.bodega.telefono'),
    provincia: t('admin.vendedor.ubicacion.provincia'),
    canton: t('admin.vendedor.ubicacion.canton'),
    direccionExacta: t('admin.vendedor.ubicacion.direccionExacta'),
    envioPropio: t('admin.vendedor.ubicacion.envioPropioTarifa'),
  }

  useEffect(() => {
    let vivo = true
    void cargarSugerenciasBodega().then((sugerencias) => {
      if (!vivo) return
      setNombresExistentes(sugerencias.nombres ?? [])
      setForm((prev) => conSugerencias(prev, sugerencias, t('admin.vendedor.bodega.nombreSugerido')))
    })
    return () => { vivo = false }
  }, [t])

  useEffect(() => () => {
    operacionCentro.current += 1
    abortarCentro.current?.abort()
  }, [])

  // Tras un intento fallido, lleva al primer campo con error y lo deja a la vista.
  useEffect(() => {
    if (intentos === 0) return
    const el = formulario.current?.querySelector<HTMLElement>('[aria-invalid="true"]')
    if (!el) return
    el.focus()
    el.scrollIntoView?.({ behavior: 'smooth', block: 'center' })
  }, [intentos])

  function textoError(clave: string | undefined): string | undefined {
    return clave ? t(`admin.vendedor.bodega.${clave}`) : undefined
  }

  // Después de todos los hooks: sin permiso de editar no se muestra el alta.
  if (!puedeEditar) return <Navigate to={volverA} replace />

  function setCampo(campo: 'nombre' | 'telefono' | 'encargado') {
    return (valor: string) => setForm((prev) => ({ ...prev, [campo]: valor }))
  }

  /** Descarta la búsqueda de zona pendiente: una respuesta tardía no debe sacar el mapa de encima del pin. */
  function cancelarCentrado() {
    abortarCentro.current?.abort()
    abortarCentro.current = null
    operacionCentro.current += 1
  }

  async function centrarEnDivision(ubicacion: UbicacionDespacho) {
    cancelarCentrado()
    const token = operacionCentro.current
    const provincial = centroProvincia(ubicacion.provincia)
    if (provincial) setCentroMapa([provincial[0], provincial[1]])
    if (!ubicacion.canton.trim()) return
    const consulta = consultaCentroDivision(ubicacion)
    if (!consulta) return
    const ctl = new AbortController()
    abortarCentro.current = ctl
    await esperarTurnoNominatim()
    if (ctl.signal.aborted || token !== operacionCentro.current) return
    const r = await buscarLugar(consulta, undefined, ctl.signal)
    if (ctl.signal.aborted || token !== operacionCentro.current) return
    if ('resultados' in r && r.resultados.length) {
      const p = r.resultados[0]
      if (p) setCentroMapa([p.latitud, p.longitud])
    }
  }

  function setUbicacion(ubicacion: UbicacionDespacho) {
    if (!mismaDivision(ubicacion, form.ubicacion)) {
      divisionManual.current = true
      direccion.cancelar()
      const hayPin = ubicacion.latitud != null && ubicacion.longitud != null
      // Completar lo que la dirección del punto no trajo no es cambiar de zona: el mapa se queda en el pin.
      if (!hayPin || !soloCompletaDivision(form.ubicacion, ubicacion)) {
        setAvisoPinDivision(hayPin)
        void centrarEnDivision(ubicacion)
      }
    }
    setForm((prev) => ({ ...prev, ubicacion }))
  }

  function fijarPunto(latitud: number, longitud: number, origen: OrigenPunto) {
    cancelarCentrado()
    if (origen === 'ubicacion') {
      divisionManual.current = false
      setAvisoPinDivision(false)
    }
    // La zona del punto anterior no sirve para este: si la búsqueda falla, «Guardar» debe pedirla.
    const vaciar = divisionManual.current ? {} : { provincia: '', canton: '', distrito: '' }
    setForm((prev) => ({ ...prev, ubicacion: { ...prev.ubicacion, ...vaciar, latitud, longitud } }))
    if (!divisionManual.current) {
      setAvisoPinDivision(false)
      void direccion.buscar({ latitud, longitud })
    } else {
      direccion.cancelar()
      setAvisoPinDivision(true)
    }
  }

  async function guardar() {
    setError(null)
    const pendientes = erroresAltaBodega(form)
    if (Object.keys(pendientes).length > 0) {
      if (pendientes.envioPropio) setMasOpciones(true)
      setIntentos((n) => n + 1)
      return
    }
    setGuardando(true)
    try {
      await crearBodegaVendedor(form)
      navigate(rutaExito ?? volverA)
    } catch (err: unknown) {
      console.error('[NuevaBodega]', err)
      const mensaje = mensajeErrorGuardarBodega(err)
      setError(textoError(claveErrorGuardarBodega(mensaje)) ?? mensaje)
    } finally {
      setGuardando(false)
    }
  }

  const contenido = (
    <div ref={formulario} className="w-full max-w-[640px]">
      <Campo
        etiqueta={t('admin.vendedor.bodega.nombre')}
        value={form.nombre}
        onChange={setCampo('nombre')}
        placeholder={t('admin.vendedor.bodega.nombrePlaceholder')}
        errorMensaje={textoError(errores.nombre)}
      />
      {nombreBodegaRepetido(form.nombre, nombresExistentes) ? (
        <p className="-mt-3 mb-4 text-xs font-semibold text-hc-text" role="status">
          {t('admin.vendedor.bodega.nombreRepetido')}
        </p>
      ) : null}
      <PhoneField
        label={t('admin.vendedor.bodega.telefono')}
        value={form.telefono}
        onChange={setCampo('telefono')}
        required
        forceDialCode
        error={textoError(errores.telefono)}
      />

      <section className="mt-6" aria-labelledby={idTitulo}>
        <h2 id={idTitulo} className="font-display text-[17px] font-bold text-hc-text">
          {t('admin.vendedor.bodega.ubicacionTitulo')}
        </h2>
        <Suspense fallback={<p className="py-4 text-sm text-hc-muted">{t('admin.recoleccion.cargandoMapa')}</p>}>
          <MapaBodega
            modo="alta"
            latitud={form.ubicacion.latitud ?? null}
            longitud={form.ubicacion.longitud ?? null}
            onCambio={fijarPunto}
            centro={centroMapa}
            sugerenciaBusqueda={[form.ubicacion.distrito, form.ubicacion.canton, form.ubicacion.provincia].filter(Boolean).join(', ')}
          />
        </Suspense>
        <p className="my-3 text-sm text-hc-text" role="status" aria-live="polite">
          {direccion.estado ? t(`admin.vendedor.bodega.${direccion.estado}`) : null}
        </p>
        {avisoPinDivision ? (
          <p className="mb-3 text-sm text-hc-danger" role="alert">{t('admin.vendedor.bodega.pinDivisionAviso')}</p>
        ) : null}
        <CamposUbicacion
          ubicacion={form.ubicacion}
          onChange={setUbicacion}
          conRetiro={false}
          errores={{
            provincia: textoError(errores.provincia),
            canton: textoError(errores.canton),
            direccionExacta: textoError(errores.direccionExacta),
          }}
        />
      </section>

      <button
        type="button"
        aria-expanded={masOpciones}
        aria-controls={idOpciones}
        onClick={() => setMasOpciones((abierto) => !abierto)}
        className="flex min-h-12 w-full items-center justify-between gap-3 rounded-xl border border-hc-border bg-hc-surface px-4 py-3 text-left"
      >
        <span>
          <span className="block text-sm font-semibold text-hc-text">{t('admin.vendedor.bodega.masOpciones')}</span>
          <span className="block text-xs text-hc-muted">{t('admin.vendedor.bodega.masOpcionesAyuda')}</span>
        </span>
        <span aria-hidden className="text-hc-muted">{masOpciones ? '−' : '+'}</span>
      </button>
      <div id={idOpciones} hidden={!masOpciones} className="mt-3">
        <InterruptorRetiro
          activo={form.ubicacion.permiteRetiroCliente}
          onCambiar={(permiteRetiroCliente) => setUbicacion({ ...form.ubicacion, permiteRetiroCliente })}
        />
        <EnvioPropioCampos
          valor={form.envioPropio ?? ENVIO_PROPIO_INICIAL}
          onChange={(envioPropio) => setForm((prev) => ({ ...prev, envioPropio }))}
        />
        <div className="mt-3">
          <Campo
            etiqueta={t('admin.vendedor.bodega.encargado')}
            value={form.encargado}
            onChange={setCampo('encargado')}
            placeholder={t('admin.vendedor.bodega.encargadoPlaceholder')}
          />
        </div>
      </div>

      <div className="mt-5 flex flex-col gap-3">
        {intentos > 0 && faltantes.length > 0 ? (
          <p className="text-sm text-hc-danger" role="alert">
            {t('admin.vendedor.bodega.faltanCampos', {
              campos: faltantes.map((campo) => etiquetaFaltante[campo]).join(', '),
            })}
          </p>
        ) : null}
        {error ? <p className="text-sm text-hc-danger" role="alert">{error}</p> : null}
        <Boton onClick={() => { void guardar() }} disabled={guardando}>
          {t(guardando ? 'admin.vendedor.bodega.guardando' : 'admin.vendedor.bodega.guardar')}
        </Boton>
      </div>
    </div>
  )

  if (soloFormulario) return contenido

  return (
    <main className="px-5 pb-8 pt-[60px]">
      <EncabezadoPagina titulo={t('admin.vendedor.bodega.nuevaTitulo')} volverA={volverA} />
      {contenido}
    </main>
  )
}

/** Default para SellerRoutes: resuelve rutas con useSellerRuta. */
export default function NuevaBodegaSellerPage() {
  const ruta = useSellerRuta()
  return <NuevaBodegaPage volverA={ruta('bodegas')} rutaExito={ruta('bodegas')} />
}
