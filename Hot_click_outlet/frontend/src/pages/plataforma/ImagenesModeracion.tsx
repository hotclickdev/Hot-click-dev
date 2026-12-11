import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { contenidoActivo } from '@/config/featureFlags'
import ContenidoRevisionAdmin from '@/features/contenido/ContenidoRevisionAdmin'
import ImagenPrivada from '@/components/ui/ImagenPrivada'
import { imagenModeracionService, type ColaImagenes, type EstadoImagen, type ImagenEnCola } from '@/services/imagenModeracionService'
import { Aviso, BOTON_PRIMARIO, BOTON_SECUNDARIO, CAMPO, Carga, Chip, Segmento, TARJETA, TITULO } from './piezas'

const FILTROS: Array<{ id: '' | EstadoImagen; label: string }> = [
  { id: '', label: 'Por revisar' },
  { id: 'PENDIENTE_REVISION', label: 'En duda' },
  { id: 'RECHAZADA', label: 'Rechazadas' },
  { id: 'APROBADA', label: 'Aprobadas' },
]

const ETIQUETA_ESTADO: Record<string, string> = {
  PENDIENTE_REVISION: 'En duda',
  RECHAZADA: 'Rechazada',
  APROBADA: 'Aprobada',
  PENDIENTE_ANALISIS: 'Analizando',
}

/** Motivo del filtro para posible menor en contexto sexual: evidencia que se ve SIEMPRE difuminada por defecto. */
const MOTIVO_MENOR = 'Posible menor en contexto inapropiado'

/** Pestaña "Imágenes": fotos que el filtro marcó en duda o rechazó. La foto se ve difuminada hasta tocarla. */
export default function ImagenesModeracion() {
  const { t } = useTranslation()
  const [vista, setVista] = useState<'fotos' | 'contenido'>('fotos')
  if (!contenidoActivo()) return <ColaFotos />
  return (
    <div className="flex flex-col gap-4">
      <Segmento
        opciones={[{ id: 'fotos', label: t('contenido.admin.pestanaFotos') }, { id: 'contenido', label: t('contenido.admin.pestana') }]}
        valor={vista}
        onChange={(id) => setVista(id as 'fotos' | 'contenido')}
        etiqueta={t('contenido.admin.pestanas')}
      />
      {vista === 'contenido' ? <ContenidoRevisionAdmin /> : <ColaFotos />}
    </div>
  )
}

function ColaFotos() {
  const [filtro, setFiltro] = useState<'' | EstadoImagen>('')
  const [marca, setMarca] = useState(0)
  const clave = `${filtro}|${marca}`
  const [resultado, setResultado] = useState<{ clave: string; cola: ColaImagenes | null; fallo: boolean } | null>(null)

  useEffect(() => {
    let vivo = true
    imagenModeracionService.listar(filtro || undefined)
      .then((r) => { if (vivo) setResultado({ clave, cola: r.data.data, fallo: false }) })
      .catch((err: unknown) => { console.error(err); if (vivo) setResultado({ clave, cola: null, fallo: true }) })
    return () => { vivo = false }
  }, [filtro, clave])

  const actual = resultado?.clave === clave ? resultado : null
  const cola = actual?.cola ?? null
  const fallo = actual?.fallo ?? false
  const cargar = () => setMarca((n) => n + 1)

  return (
    <div className="flex flex-col gap-4">
      <Segmento opciones={FILTROS} valor={filtro} onChange={(id) => setFiltro(id as '' | EstadoImagen)} etiqueta="Filtro de imágenes" />
      {fallo && <Aviso>No se pudo cargar la cola de imágenes.</Aviso>}
      {!actual && <Carga />}
      {cola && (
        <>
          <Aviso tono={cola.modo === 'activo' ? 'azul' : 'aviso'}>
            {cola.modo === 'activo'
              ? 'Modo real: una foto en duda no se publica hasta que la apruebes.'
              : 'Modo prueba: las fotos ya están publicadas. Esto solo registra lo que el filtro haría.'}
          </Aviso>
          {cola.items.length === 0 && <Aviso>No hay fotos en esta vista.</Aviso>}
          <ul className="grid gap-3 md:grid-cols-2">
            {cola.items.map((item) => <FilaImagen key={item.id} item={item} onListo={cargar} />)}
          </ul>
        </>
      )}
    </div>
  )
}

function FilaImagen({ item, onListo }: Readonly<{ item: ImagenEnCola; onListo: () => void }>) {
  const [ver, setVer] = useState(false)
  const sensible = item.motivo === MOTIVO_MENOR
  const [confirmar, setConfirmar] = useState(false)
  const [motivo, setMotivo] = useState('')
  const [ocupado, setOcupado] = useState(false)
  const [error, setError] = useState('')

  async function correr(accion: () => Promise<unknown>) {
    setOcupado(true)
    setError('')
    try {
      await accion()
      onListo()
    } catch (err) {
      console.error(err)
      setError('No se pudo guardar la decisión.')
    } finally {
      setOcupado(false)
    }
  }

  return (
    <li className={`${TARJETA} flex flex-col gap-3`}>
      {sensible && (
        <Aviso tono="aviso">
          Posible menor: la evidencia queda difuminada y guardada en privado. No la descargues ni la reenvíes; la
          denuncia se decide a mano.
        </Aviso>
      )}
      <button
        type="button"
        onClick={() => {
          if (ver) { setVer(false); setConfirmar(false); return }
          if (sensible && !confirmar) { setConfirmar(true); return }
          setVer(true)
        }}
        className="relative overflow-hidden rounded-[12px] bg-hc-n-100"
        aria-label={ver ? 'Ocultar foto' : 'Mostrar foto'}
      >
        {sensible && !confirmar ? (
          <div className="aspect-square w-full" aria-hidden="true" />
        ) : (
          <ImagenPrivada
            src={imagenModeracionService.rutaArchivo(item.id)}
            alt="Foto en revisión"
            className={`aspect-square w-full object-contain transition ${ver ? '' : 'blur-2xl'}`}
          />
        )}
        {!ver && (
          <span className="absolute inset-0 grid place-items-center text-sm font-semibold text-hc-n-900">
            {sensible && confirmar ? 'Tocar otra vez para ver la evidencia' : 'Tocar para ver'}
          </span>
        )}
      </button>
      <div className="flex flex-wrap items-center gap-2">
        <h3 className={TITULO}>{item.motivo || 'Sin motivo'}</h3>
        <Chip tono={tonoEstado(item.estado)}>
          {ETIQUETA_ESTADO[item.estado] ?? item.estado}
        </Chip>
      </div>
      <p className="text-xs leading-5 text-hc-n-600">
        {item.origen} · negocio {item.empresaId ?? 'sin negocio'} · {new Date(item.creadoEn).toLocaleString('es-CR')}
        {item.enCuarentena ? ' · en cuarentena (no publicada)' : ' · publicada'}
      </p>
      <Puntajes puntajes={item.puntajes} />
      {item.estado !== 'APROBADA' && (
        <>
          <label className="block text-[13px] font-semibold text-hc-n-600">
            <span>Motivo si rechazás</span>
            <input value={motivo} onChange={(e) => setMotivo(e.target.value)} className={`mt-1 ${CAMPO}`} />
          </label>
          {error && <p className="text-sm text-hc-primary-text">{error}</p>}
          <div className="flex flex-wrap gap-2">
            <button type="button" className={BOTON_PRIMARIO} disabled={ocupado}
              onClick={() => void correr(() => imagenModeracionService.aprobar(item.id))}>
              Aprobar
            </button>
            {item.estado !== 'RECHAZADA' && (
              <button type="button" className={BOTON_SECUNDARIO} disabled={ocupado || motivo.trim().length < 3}
                onClick={() => void correr(() => imagenModeracionService.rechazar(item.id, motivo.trim()))}>
                Rechazar
              </button>
            )}
          </div>
        </>
      )}
    </li>
  )
}

function tonoEstado(estado: string): 'alerta' | 'ok' | 'aviso' {
  if (estado === 'RECHAZADA') return 'alerta'
  if (estado === 'APROBADA') return 'ok'
  return 'aviso'
}

function Puntajes({ puntajes }: Readonly<{ puntajes: ImagenEnCola['puntajes'] }>) {
  if (!puntajes) return null
  const filas = Object.entries(puntajes).flatMap(([proveedor, r]) => {
    if (!r || typeof r !== 'object' || !('puntajes' in r)) return []
    if (r.ok === false) return [`${proveedor}: ${r.detalle ?? 'sin respuesta'}`]
    const altos = Object.entries(r.puntajes ?? {}).filter(([, v]) => v >= 0.4).map(([k, v]) => `${k} ${v.toFixed(2)}`)
    return [`${proveedor}: ${altos.length ? altos.join(', ') : 'todo bajo'}`]
  })
  if (filas.length === 0) return null
  return <p className="text-xs text-hc-n-600">{filas.join(' · ')}</p>
}
