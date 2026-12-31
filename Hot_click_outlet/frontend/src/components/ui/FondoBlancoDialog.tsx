import { useEffect, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import Modal from '@/components/ui/Modal'
import {
  claveErrorFondoBlanco, codigoDeError, encolarFondoBlanco, estadoFondoBlanco, type CupoFondoBlanco,
} from '@/components/ui/fondoBlanco'
import { esperarFondoBlanco } from '@/components/ui/fondoBlancoEspera'

const ESPERA_MS = 2000
/** Un poco más que el tiempo máximo del servidor (cola + trabajo). */
const MAX_INTENTOS = 70

export type FondoBlancoDialogProps = {
  /** URL de la foto original ya subida. */
  url: string
  cupo: CupoFondoBlanco | null
  /** Recibe la vista previa (data URL JPG) cuando el vendedor elige "Usar". */
  onUsar: (imagen: string) => Promise<void>
  onCerrar: () => void
}

type Fase = { tipo: 'procesando' } | { tipo: 'listo'; imagen: string } | { tipo: 'error'; clave: string; imagen?: string }

/** Vista antes/después del fondo blanco: el vendedor elige "Usar" o "Descartar". La original no se toca. */
export default function FondoBlancoDialog({ url, cupo, onUsar, onCerrar }: Readonly<FondoBlancoDialogProps>) {
  const { t } = useTranslation()
  const [fase, setFase] = useState<Fase>({ tipo: 'procesando' })
  const [subiendo, setSubiendo] = useState(false)
  /** Marca de la ejecución viva y del cierre: evita pantallazos de promesas viejas. */
  const cerrado = useRef(false)
  const usando = useRef(false)

  useEffect(() => {
    let cancelada = false
    cerrado.current = false
    let temporizador: ReturnType<typeof setTimeout> | undefined
    const dormir = (ms: number) => new Promise<void>((ok) => { temporizador = setTimeout(ok, ms) })
    const correr = async () => {
      try {
        const e = await encolarFondoBlanco(url)
        const r = await esperarFondoBlanco(
          () => estadoFondoBlanco(e.id),
          () => dormir(ESPERA_MS),
          { cancelado: () => cancelada, intentos: MAX_INTENTOS },
        )
        if (!cancelada && r.tipo !== 'cancelado') setFase(r)
      } catch (err: unknown) {
        if (!cancelada) setFase({ tipo: 'error', clave: claveErrorFondoBlanco(codigoDeError(err)) })
      }
    }
    void correr()
    return () => {
      cancelada = true
      cerrado.current = true
      if (temporizador) clearTimeout(temporizador)
    }
  }, [url])

  const usar = async () => {
    const imagen = fase.tipo === 'listo' ? fase.imagen : fase.tipo === 'error' ? fase.imagen : undefined
    if (!imagen || usando.current || cerrado.current) return
    usando.current = true
    setSubiendo(true)
    try {
      await onUsar(imagen)
    } catch {
      if (!cerrado.current) {
        setFase({ tipo: 'error', clave: 'fondoBlancoError', imagen })
        setSubiendo(false)
      }
    } finally {
      usando.current = false
    }
  }

  const cerrar = () => {
    cerrado.current = true
    onCerrar()
  }
  const imagenLista = fase.tipo === 'listo' ? fase.imagen : fase.tipo === 'error' ? fase.imagen : undefined

  return (
    <Modal open onClose={subiendo ? undefined : cerrar} title={t('multiImagePicker.fondoBlancoTitulo')} size="lg" variante="clasica">
      <div className="grid grid-cols-2 gap-3">
        <figure className="flex flex-col gap-1">
          <img src={url} alt={t('multiImagePicker.fondoBlancoAntes')} className="aspect-square w-full rounded-xl border border-white/10 object-contain bg-black/20" />
          <figcaption className="text-center text-xs text-[#8e8e9a]">{t('multiImagePicker.fondoBlancoAntes')}</figcaption>
        </figure>
        <figure className="flex flex-col gap-1">
          <div className="flex aspect-square w-full items-center justify-center overflow-hidden rounded-xl border border-white/10 bg-white">
            {(fase.tipo === 'listo' || (fase.tipo === 'error' && fase.imagen)) && (
              <img src={fase.imagen} alt={t('multiImagePicker.fondoBlancoDespues')} className="h-full w-full object-contain" />
            )}
            {fase.tipo === 'procesando' && (
              <span role="status" aria-label={t('multiImagePicker.fondoBlancoProcesando')} className="size-6 animate-spin rounded-full border-2 border-[#4f7cff]/30 border-t-[#4f7cff]" />
            )}
          </div>
          <figcaption className="text-center text-xs text-[#8e8e9a]">{t('multiImagePicker.fondoBlancoDespues')}</figcaption>
        </figure>
      </div>

      {fase.tipo === 'procesando' && <p className="text-sm text-[#8e8e9a]">{t('multiImagePicker.fondoBlancoProcesando')}</p>}
      {fase.tipo === 'error' && <p role="alert" className="text-sm text-red-400">{t(`multiImagePicker.${fase.clave}`)}</p>}
      <p className="text-xs text-[#8e8e9a]">
        {t('multiImagePicker.fondoBlancoOriginal')}
        {cupo?.restantes !== undefined && cupo.limite !== undefined && (
          <> {t('multiImagePicker.fondoBlancoCupo', { restantes: cupo.restantes, limite: cupo.limite })}</>
        )}
      </p>

      <div className="flex justify-end gap-2">
        <button type="button" onClick={cerrar} disabled={subiendo}
          className="min-h-[44px] rounded-xl border border-white/15 px-4 py-2 text-sm text-[#e8e8ed] hover:bg-white/5 disabled:opacity-50">
          {t('multiImagePicker.fondoBlancoDescartar')}
        </button>
        <button type="button" onClick={() => { void usar() }} disabled={!imagenLista || subiendo}
          className="min-h-[44px] rounded-xl bg-[#4f7cff] px-4 py-2 text-sm font-medium text-white disabled:opacity-50">
          {subiendo ? t('multiImagePicker.fondoBlancoSubiendo') : t('multiImagePicker.fondoBlancoUsar')}
        </button>
      </div>
    </Modal>
  )
}
