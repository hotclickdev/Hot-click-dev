import { useEffect, useMemo, useRef, useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Link, Navigate, useLocation } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { BTN_CONTORNO, ENLACE, TEXTO_ERROR } from '@/features/contenido/estilos'
import { cargarCategorias, crearApiImportacion } from './importarApi'
import { leerArchivo } from './leerArchivo'
import { apartarExistentes, importarEnLotes, type Corte, type FilaEnvio } from './lotes'
import { asignarColumna, mapeoVacio, sugerirMapeo } from './mapeo'
import PasoArchivo from './PasoArchivo'
import PasoColumnas from './PasoColumnas'
import PasoResultado from './PasoResultado'
import PasoRevisar from './PasoRevisar'
import { useImportarDisponible } from './permiso'
import { ErrorArchivo, type Mapeo, type TablaArchivo } from './tipos'
import { validarTabla } from './validar'

const PASOS = ['archivo', 'columnas', 'revisar', 'resultado'] as const
type Paso = (typeof PASOS)[number]

/** `/pyme/productos/importar` → `/pyme/productos`: sirve igual para los tres planes. */
const rutaDeProductos = (pathname: string) => pathname.replace(/\/importar\/?$/, '')

/** Importar productos desde CSV o Excel (`VITE_FF_IMPORTAR_PRODUCTOS`). Dueño y editor; los demás vuelven a la lista. */
export default function ImportarProductosPage() {
  const disponible = useImportarDisponible()
  const rutaProductos = rutaDeProductos(useLocation().pathname)
  if (!disponible) return <Navigate to={rutaProductos} replace />
  return <Asistente rutaProductos={rutaProductos} />
}

function Asistente({ rutaProductos }: Readonly<{ rutaProductos: string }>) {
  const { t } = useTranslation()
  const [paso, setPaso] = useState<Paso>('archivo')
  const [leyendo, setLeyendo] = useState(false)
  const [errorArchivo, setErrorArchivo] = useState<string | null>(null)
  const [tabla, setTabla] = useState<TablaArchivo | null>(null)
  const [mapeo, setMapeo] = useState<Mapeo>(mapeoVacio)
  const [categoriaPorDefecto, setCategoriaPorDefecto] = useState<number | null>(null)
  const [publicar, setPublicar] = useState(true)
  const [envio, setEnvio] = useState<FilaEnvio[]>([])
  const [corte, setCorte] = useState<Corte | null>(null)
  const [importando, setImportando] = useState(false)
  const [deteniendo, setDeteniendo] = useState(false)
  const detener = useRef(false)
  /** Productos que ya existían antes de esta importación; se lee una vez y se conserva entre reintentos. */
  const idsPrevios = useRef<ReadonlySet<number> | null>(null)

  const categorias = useQuery({ queryKey: ['importar-productos', 'categorias'], queryFn: cargarCategorias })
  const opciones = useMemo(() => categorias.data ?? [], [categorias.data])
  const filas = useMemo(
    () => (tabla ? validarTabla(tabla, mapeo, opciones, categoriaPorDefecto) : []),
    [tabla, mapeo, opciones, categoriaPorDefecto],
  )

  // Al salir de la pantalla no se mandan más lotes (el que está en curso termina en el servidor).
  useEffect(() => {
    detener.current = false
    return () => { detener.current = true }
  }, [])

  useEffect(() => {
    if (!importando) return undefined
    const avisar = (e: BeforeUnloadEvent) => { e.preventDefault() }
    globalThis.addEventListener('beforeunload', avisar)
    return () => globalThis.removeEventListener('beforeunload', avisar)
  }, [importando])

  async function elegirArchivo(archivo: File) {
    setLeyendo(true)
    setErrorArchivo(null)
    try {
      const nueva = await leerArchivo(archivo)
      setTabla(nueva)
      setMapeo(sugerirMapeo(nueva.encabezados))
      setPaso('columnas')
    } catch (e) {
      setErrorArchivo(e instanceof ErrorArchivo ? e.codigo : 'ilegible')
    } finally {
      setLeyendo(false)
    }
  }

  async function enviar(inicial: FilaEnvio[]) {
    const api = crearApiImportacion(publicar)
    detener.current = false
    setDeteniendo(false)
    setCorte(null)
    setImportando(true)
    let actuales = inicial
    try {
      if (idsPrevios.current === null) {
        const catalogo = await api.leerCatalogo()
        idsPrevios.current = new Set(catalogo.map((p) => p.id))
        actuales = apartarExistentes(inicial, catalogo)
        setEnvio(actuales)
      }
      const resultado = await importarEnLotes(actuales, {
        api,
        idsPrevios: idsPrevios.current,
        alAvanzar: setEnvio,
        debeDetenerse: () => detener.current,
      })
      setEnvio(resultado.filas)
      setCorte(resultado.corte)
    } catch {
      // Solo falla la lectura inicial del catálogo: todavía no se envió nada.
      setCorte({ tipo: 'verificacion' })
    } finally {
      setImportando(false)
    }
  }

  function importar() {
    const listas = filas.flatMap((f): FilaEnvio[] => (f.producto ? [{ numero: f.numero, producto: f.producto, estado: 'pendiente' }] : []))
    idsPrevios.current = null
    setEnvio(listas)
    setPaso('resultado')
    void enviar(listas)
  }

  function empezarDeNuevo() {
    setTabla(null)
    setErrorArchivo(null)
    setEnvio([])
    setCorte(null)
    setPaso('archivo')
  }

  return (
    <div className="mx-auto flex max-w-4xl flex-col gap-4 px-4 py-5">
      <div>
        {!importando && <Link to={rutaProductos} className={`${ENLACE} inline-flex min-h-11 items-center text-sm`}>{t('importarProductos.volver')}</Link>}
        <h1 className="font-display text-[22px] font-bold leading-tight text-hc-text">{t('importarProductos.titulo')}</h1>
        <p className="mt-0.5 text-sm text-hc-muted">{t('importarProductos.subtitulo')}</p>
      </div>

      <ol aria-label={t('importarProductos.pasosAria')} className="flex flex-wrap gap-x-4 gap-y-1 text-xs">
        {PASOS.map((p, i) => (
          <li key={p} aria-current={p === paso ? 'step' : undefined} className={p === paso ? 'font-bold text-hc-link' : 'text-hc-muted'}>
            {i + 1}. {t(`importarProductos.pasos.${p}`)}
          </li>
        ))}
      </ol>

      {categorias.isError && (
        <div role="alert" className="flex flex-col items-start gap-2">
          <p className={TEXTO_ERROR}>{t('importarProductos.errorCategorias')}</p>
          <button type="button" className={BTN_CONTORNO} onClick={() => void categorias.refetch()}>{t('importarProductos.reintentar')}</button>
        </div>
      )}

      {paso === 'archivo' && (
        <PasoArchivo
          leyendo={leyendo}
          error={errorArchivo}
          categoriaEjemplo={opciones[0]?.nombre ?? ''}
          alElegir={(archivo) => void elegirArchivo(archivo)}
        />
      )}
      {paso === 'columnas' && tabla && (
        <PasoColumnas
          tabla={tabla}
          mapeo={mapeo}
          categorias={opciones}
          categoriaPorDefecto={categoriaPorDefecto}
          alMapear={(campo, columna) => setMapeo((m) => asignarColumna(m, campo, columna))}
          alElegirCategoria={setCategoriaPorDefecto}
          alVolver={empezarDeNuevo}
          alSeguir={() => setPaso('revisar')}
        />
      )}
      {paso === 'revisar' && (
        <PasoRevisar
          filas={filas}
          publicar={publicar}
          alPublicar={setPublicar}
          alVolver={() => setPaso('columnas')}
          alImportar={importar}
        />
      )}
      {paso === 'resultado' && (
        <PasoResultado
          filas={filas}
          envio={envio}
          corte={corte}
          importando={importando}
          deteniendo={deteniendo}
          rutaProductos={rutaProductos}
          alDetener={() => { detener.current = true; setDeteniendo(true) }}
          alContinuar={() => void enviar(envio)}
          alEmpezar={empezarDeNuevo}
        />
      )}
    </div>
  )
}
