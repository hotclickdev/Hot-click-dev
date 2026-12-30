import { useEffect, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import FondoBlancoDialog from '@/components/ui/FondoBlancoDialog'
import { consultarCupoFondoBlanco, dataUrlAArchivo, type CupoFondoBlanco } from '@/components/ui/fondoBlanco'
import { errorValidacionFoto, ACCEPT_FOTO_PRODUCTO } from '@/prototipo/compartido/fotoProductoValidacion'
import { comprimirParaSubir, MAX_BYTES_IMAGEN } from '@/utils/comprimirImagen'
import { confirmarAntesDeSubir } from '@/utils/avisoDesnudez/confirmarFoto'
import { contenidoService, LIMITES_CONTENIDO } from '@/services/contenidoService'
import { claveErrorContenido, clasificarErrorContenido } from './contenidoErrores'
import { repartirFotos } from './repartoFotos'
import { BTN_CONTORNO, TARJETA, TEXTO_ERROR } from './estilos'

type Props = Readonly<{
  imagenes: string[]
  /** URLs que el servidor dejó «en revisión». */
  enRevision: ReadonlySet<string>
  habilitado: boolean
  onAgregar: (url: string, enRevision: boolean) => void
  onQuitar: (url: string) => void
  onReemplazar: (vieja: string, nueva: string, enRevision: boolean) => void
}>

type Rechazo = { id: number; nombre: string; mensaje: string }

let contadorRechazos = 0

/** Sube de a una: valida, avisa si la foto parece dudosa, comprime y la manda. Si el servidor la rechaza, no se agrega. */
export default function FotosUploader({ imagenes, enRevision, habilitado, onAgregar, onQuitar, onReemplazar }: Props) {
  const { t } = useTranslation()
  const entrada = useRef<HTMLInputElement | null>(null)
  const [subiendo, setSubiendo] = useState(0)
  const [rechazos, setRechazos] = useState<Rechazo[]>([])
  const [cupo, setCupo] = useState<CupoFondoBlanco | null>(null)
  const [fondoDe, setFondoDe] = useState<string | null>(null)

  useEffect(() => {
    let vivo = true
    void consultarCupoFondoBlanco().then((c) => { if (vivo) setCupo(c) })
    return () => { vivo = false }
  }, [])

  const rechazar = (nombre: string, mensaje: string) =>
    setRechazos((r) => [...r, { id: ++contadorRechazos, nombre, mensaje }])

  async function subirUna(file: File): Promise<void> {
    const invalida = errorValidacionFoto(file)
    if (invalida) { rechazar(file.name, invalida); return }
    if (!(await confirmarAntesDeSubir(file))) return
    try {
      const lista = await comprimirParaSubir(file)
      if (lista.size > MAX_BYTES_IMAGEN) { rechazar(file.name, t('contenido.errores.grande')); return }
      const r = await contenidoService.subirImagen(lista)
      onAgregar(r.url, r.enRevision || r.estado === 'EN_REVISION')
    } catch (err) {
      const e = clasificarErrorContenido(err)
      rechazar(file.name, e.mensaje ?? t(`contenido.errores.${claveErrorContenido(e)}`))
    }
  }

  async function alElegir(lista: FileList | null) {
    const archivos = Array.from(lista ?? [])
    if (entrada.current) entrada.current.value = ''
    if (archivos.length === 0) return
    const { suben, sobran } = repartirFotos(LIMITES_CONTENIDO.imagenes, archivos, imagenes.length)
    for (const f of sobran) {
      rechazar(f.name, t('contenido.medios.limiteFotos', { max: LIMITES_CONTENIDO.imagenes }))
    }
    if (suben.length === 0) return
    setSubiendo(suben.length)
    try {
      for (const f of suben) {
        await subirUna(f)
        setSubiendo((n) => n - 1)
      }
    } finally {
      setSubiendo(0)
    }
  }

  async function usarFondoBlanco(imagen: string) {
    if (fondoDe === null) return
    const lista = await comprimirParaSubir(await dataUrlAArchivo(imagen, 'fondo-blanco.jpg'))
    const r = await contenidoService.subirImagen(lista)
    onReemplazar(fondoDe, r.url, r.enRevision || r.estado === 'EN_REVISION')
    setFondoDe(null)
    void consultarCupoFondoBlanco().then(setCupo)
  }

  const puedeQuitarFondo = cupo?.activo === true && (cupo.restantes ?? 1) > 0
  const lleno = imagenes.length >= LIMITES_CONTENIDO.imagenes

  return (
    <div className="flex flex-col gap-3">
      <div className="flex flex-wrap items-center gap-3">
        <input
          ref={entrada}
          type="file"
          multiple
          accept={ACCEPT_FOTO_PRODUCTO}
          className="sr-only"
          tabIndex={-1}
          aria-hidden="true"
          data-testid="contenido-input-fotos"
          disabled={!habilitado}
          onChange={(e) => void alElegir(e.target.files)}
        />
        <button
          type="button"
          className={BTN_CONTORNO}
          disabled={!habilitado || lleno || subiendo > 0}
          onClick={() => entrada.current?.click()}
        >
          {subiendo > 0 ? t('contenido.medios.subiendoFoto') : t('contenido.medios.elegirFotos')}
        </button>
        <div role="status" className="text-sm text-hc-muted">
          {subiendo > 0
            ? t('contenido.medios.subiendoFoto')
            : t('contenido.medios.fotosContador', { cantidad: imagenes.length, max: LIMITES_CONTENIDO.imagenes })}
        </div>
      </div>
      <p className="text-xs text-hc-muted">{t('contenido.medios.fotosAyuda')}</p>

      {rechazos.map((r) => (
        <div key={r.id} role="alert" className={`${TARJETA} flex items-start justify-between gap-3`}>
          <div>
            <p className="text-sm font-semibold text-hc-text">{t('contenido.medios.rechazada', { nombre: r.nombre })}</p>
            <p className={TEXTO_ERROR}>{r.mensaje}</p>
          </div>
          <button
            type="button"
            className="min-h-11 min-w-11 text-lg text-hc-muted"
            aria-label={t('contenido.medios.descartarAviso')}
            onClick={() => setRechazos((lista) => lista.filter((x) => x.id !== r.id))}
          >
            ×
          </button>
        </div>
      ))}

      {imagenes.length > 0 && (
        <ul className="grid grid-cols-2 gap-3 sm:grid-cols-3">
          {imagenes.map((url, i) => (
            <li key={url} className="flex flex-col gap-2 rounded-[14px] border border-hc-border bg-hc-surface p-2">
              <img src={url} alt={t('contenido.medios.fotoAlt', { n: i + 1 })} className="aspect-square w-full rounded-[10px] object-cover" />
              {enRevision.has(url) && (
                <span
                  title={t('contenido.medios.enRevisionAyuda')}
                  className="inline-flex w-fit rounded-full bg-hc-warning-bg px-2.5 py-0.5 text-xs font-semibold text-hc-warning"
                >
                  {t('contenido.medios.enRevision')}
                </span>
              )}
              <div className="flex flex-wrap gap-2">
                {puedeQuitarFondo && (
                  <button type="button" className="min-h-11 text-sm font-semibold text-hc-link underline" onClick={() => setFondoDe(url)}>
                    {t('contenido.medios.quitarFondo')}
                  </button>
                )}
                <button type="button" className="min-h-11 text-sm font-semibold text-hc-primary-text underline" onClick={() => onQuitar(url)}>
                  {t('contenido.medios.quitar')}
                </button>
              </div>
            </li>
          ))}
        </ul>
      )}

      {fondoDe !== null && (
        <FondoBlancoDialog url={fondoDe} cupo={cupo} onUsar={usarFondoBlanco} onCerrar={() => setFondoDe(null)} />
      )}
    </div>
  )
}
