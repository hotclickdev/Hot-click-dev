import { useState } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { Link, Navigate, useNavigate, useParams } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import {
  contenidoService, TIPOS_CONTENIDO, type ContenidoVista, type EstadoContenido, type VideoSubido,
} from '@/services/contenidoService'
import { clasificarErrorContenido } from './contenidoErrores'
import {
  aCuerpo, aFormulario, FORMULARIO_VACIO, hayErrores, validarContenido,
  type ErroresContenido, type FormularioContenido,
} from './contenidoValidacion'
import { BTN_CONTORNO, BTN_PRIMARIO, chipOpcion, ENLACE, TEXTO_ERROR } from './estilos'
import PasoMedios from './PasoMedios'
import PasoProductos from './PasoProductos'
import PasoTexto from './PasoTexto'
import type { VideoActual } from './VideoUploader'
import { useBaseContenido } from './useBaseContenido'
import { usePuede } from '@/utils/capacidades'

const PASOS = ['tipo', 'medios', 'texto', 'productos'] as const

/** Claves de error que corresponden a cada paso, para no mostrar errores de pasos que todavía no se tocaron. */
const ERRORES_DEL_PASO: Record<number, ReadonlyArray<keyof ErroresContenido>> = {
  0: ['tipo'],
  1: ['video', 'videoDoble', 'imagenes'],
  2: ['titulo', 'intro', 'pasos'],
  3: ['productos'],
}

function soloDelPaso(errores: ErroresContenido, paso: number): ErroresContenido {
  const claves = ERRORES_DEL_PASO[paso] ?? []
  return Object.fromEntries(Object.entries(errores).filter(([k]) => claves.includes(k as keyof ErroresContenido)))
}

/** Pantalla de alta y edición. Para editar espera a cargar el contenido y arranca el formulario con él. */
export default function ContenidoFormPage() {
  const { id } = useParams()
  const { t } = useTranslation()
  const base = useBaseContenido()
  const puedeEditar = usePuede('editar')
  const idNumero = id ? Number(id) : null
  const { data, isLoading, isError } = useQuery({
    queryKey: ['contenido', 'detalle', idNumero],
    queryFn: () => contenidoService.obtener(idNumero as number),
    enabled: puedeEditar && idNumero !== null,
  })

  if (!puedeEditar) return <Navigate to={`${base}/contenido`} replace />
  if (idNumero !== null && isLoading) return <p className="p-4 text-sm text-hc-muted">{t('contenido.cargando')}</p>
  if (idNumero !== null && (isError || !data)) {
    return (
      <div className="p-4">
        <p role="alert" className={TEXTO_ERROR}>{t('contenido.errorCarga')}</p>
        <Link to={`${base}/contenido`} className={ENLACE}>{t('contenido.form.volver')}</Link>
      </div>
    )
  }
  return <Formulario inicial={data ?? null} />
}

function videoDe(c: ContenidoVista | null): VideoActual | null {
  if (!c?.videoClave) return null
  return { clave: c.videoClave, url: c.videoArchivoUrl, poster: c.posterUrl, enRevision: c.videoEnRevision }
}

function Formulario({ inicial }: Readonly<{ inicial: ContenidoVista | null }>) {
  const { t } = useTranslation()
  const navigate = useNavigate()
  const base = useBaseContenido()
  const cliente = useQueryClient()
  const [form, setForm] = useState<FormularioContenido>(inicial ? aFormulario(inicial) : FORMULARIO_VACIO)
  const [video, setVideo] = useState<VideoActual | null>(videoDe(inicial))
  const [enRevision, setEnRevision] = useState<ReadonlySet<string>>(new Set())
  const [paso, setPaso] = useState(0)
  const [errores, setErrores] = useState<ErroresContenido>({})
  const [ocupado, setOcupado] = useState<'guardar' | 'publicar' | null>(null)
  const [fallo, setFallo] = useState<string | null>(null)
  const [id, setId] = useState<number | null>(inicial?.id ?? null)

  const cambiar = (c: Partial<FormularioContenido>) => setForm((f) => ({ ...f, ...c }))
  const portada = form.imagenes[0] ?? video?.poster ?? null

  function irAPaso(n: number) {
    setErrores({})
    setPaso(n)
  }

  function siguiente() {
    const e = soloDelPaso(validarContenido(form, false), paso)
    setErrores(e)
    if (!hayErrores(e)) setPaso((p) => Math.min(PASOS.length - 1, p + 1))
  }

  async function guardar(paraPublicar: boolean) {
    const e = validarContenido(form, paraPublicar)
    setErrores(e)
    setFallo(null)
    if (hayErrores(e)) {
      // Lleva al primer paso con errores para que se vean.
      const primero = [0, 1, 2, 3].find((n) => hayErrores(soloDelPaso(e, n)))
      if (primero !== undefined) setPaso(primero)
      return
    }
    setOcupado(paraPublicar ? 'publicar' : 'guardar')
    try {
      const cuerpo = aCuerpo(form)
      const guardado = id === null ? await contenidoService.crear(cuerpo) : await contenidoService.actualizar(id, cuerpo)
      setId(guardado.id)
      let estado: EstadoContenido = guardado.estado
      if (paraPublicar) estado = (await contenidoService.publicar(guardado.id)).estado
      void cliente.invalidateQueries({ queryKey: ['contenido'] })
      navigate(`${base}/contenido`, { state: { aviso: estado } })
    } catch (err) {
      const c = clasificarErrorContenido(err)
      setFallo((c.categoria === 'INVALIDO' || c.categoria === 'RECHAZO') && c.mensaje ? c.mensaje : t('contenido.form.errorGuardar'))
    } finally {
      setOcupado(null)
    }
  }

  const alSubirVideo = (v: VideoSubido) => {
    cambiar({ videoClave: v.videoClave, videoUrl: '' })
    setVideo({ clave: v.videoClave, url: v.videoUrl, poster: v.posterUrl, enRevision: v.enRevision })
  }

  return (
    <div className="mx-auto flex max-w-2xl flex-col gap-5 px-4 py-5">
      <header className="flex flex-col gap-1">
        <Link to={`${base}/contenido`} className={`${ENLACE} text-sm`}>← {t('contenido.form.volver')}</Link>
        <h1 className="font-display text-[22px] font-bold leading-tight text-hc-text">
          {inicial ? t('contenido.form.tituloEditar') : t('contenido.form.tituloNuevo')}
        </h1>
        {inicial?.estado === 'PUBLICADO' && <p className="text-sm text-hc-muted">{t('contenido.form.editarAviso')}</p>}
        <p className="text-sm text-hc-muted" aria-live="polite">{t('contenido.form.paso', { actual: paso + 1, total: PASOS.length })}</p>
      </header>

      <nav aria-label={t('contenido.form.navegacion')}>
        <ol className="flex flex-wrap gap-2">
          {PASOS.map((k, i) => (
            <li key={k}>
              <button type="button" className={chipOpcion(i === paso)} aria-current={i === paso ? 'step' : undefined} onClick={() => irAPaso(i)}>
                {i + 1}. {t(`contenido.form.pasos.${k}`)}
              </button>
            </li>
          ))}
        </ol>
      </nav>

      {paso === 0 && (
        <section className="flex flex-col gap-3" aria-labelledby="contenido-tipo-titulo">
          <h2 id="contenido-tipo-titulo" className="font-display text-base font-bold text-hc-text">{t('contenido.form.tipoPregunta')}</h2>
          <div className="flex flex-wrap gap-2" role="group" aria-labelledby="contenido-tipo-titulo">
            {TIPOS_CONTENIDO.map((tipo) => (
              <button key={tipo} type="button" aria-pressed={form.tipo === tipo} className={chipOpcion(form.tipo === tipo)} onClick={() => cambiar({ tipo })}>
                {t(`contenido.tipos.${tipo}.titulo`)}
              </button>
            ))}
          </div>
          {form.tipo && <p className="text-sm text-hc-muted">{t(`contenido.tipos.${form.tipo}.detalle`)}</p>}
          {errores.tipo && <p role="alert" className={TEXTO_ERROR}>{t(`contenido.validacion.${errores.tipo}`)}</p>}
        </section>
      )}

      {paso === 1 && (
        <PasoMedios
          form={form}
          errores={errores}
          enRevision={enRevision}
          video={video}
          onCambio={cambiar}
          onFotoAgregada={(url, rev) => {
            setForm((f) => ({ ...f, imagenes: [...f.imagenes, url] }))
            if (rev) setEnRevision((s) => new Set(s).add(url))
          }}
          onFotoQuitada={(url) => setForm((f) => ({ ...f, imagenes: f.imagenes.filter((u) => u !== url) }))}
          onFotoReemplazada={(vieja, nueva, rev) => {
            setForm((f) => ({ ...f, imagenes: f.imagenes.map((u) => (u === vieja ? nueva : u)) }))
            if (rev) setEnRevision((s) => new Set(s).add(nueva))
          }}
          onVideoSubido={alSubirVideo}
          onVideoQuitado={() => { cambiar({ videoClave: '' }); setVideo(null) }}
        />
      )}

      {paso === 2 && <PasoTexto form={form} errores={errores} onCambio={cambiar} />}
      {paso === 3 && <PasoProductos form={form} errores={errores} portada={portada} onCambio={cambiar} />}

      {hayErrores(errores) && <p role="alert" className={TEXTO_ERROR}>{t('contenido.form.arregla')}</p>}
      {fallo && <p role="alert" className={TEXTO_ERROR}>{fallo}</p>}

      <div className="flex flex-wrap items-center gap-3">
        {paso > 0 && <button type="button" className={BTN_CONTORNO} onClick={() => irAPaso(paso - 1)}>{t('contenido.form.atras')}</button>}
        {paso < PASOS.length - 1 && <button type="button" className={BTN_CONTORNO} onClick={siguiente}>{t('contenido.form.siguiente')}</button>}
        <button type="button" className={BTN_CONTORNO} disabled={ocupado !== null} onClick={() => void guardar(false)}>
          {ocupado === 'guardar' ? t('contenido.form.guardando') : t('contenido.form.guardarBorrador')}
        </button>
        {paso === PASOS.length - 1 && (
          <button type="button" className={BTN_PRIMARIO} disabled={ocupado !== null} onClick={() => void guardar(true)}>
            {ocupado === 'publicar' ? t('contenido.form.publicando') : t('contenido.form.publicar')}
          </button>
        )}
      </div>
    </div>
  )
}
