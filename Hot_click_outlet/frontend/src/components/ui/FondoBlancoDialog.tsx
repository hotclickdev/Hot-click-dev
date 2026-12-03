import { useEffect, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import Modal from '@/components/ui/Modal'
import {
  claveErrorFondoBlanco, codigoDeError, encolarFondoBlanco, estadoFondoBlanco, type CupoFondoBlanco,
} from '@/components/ui/fondoBlanco'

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

type Fase = { tipo: 'procesando' } | { tipo: 'listo'; imagen: string } | { tipo: 'error'; clave: string }

/** Vista antes/después del fondo blanco: el vendedor elige "Usar" o "Descartar". La original no se toca. */
export default function FondoBlancoDialog({ url, cupo, onUsar, onCerrar }: Readonly<FondoBlancoDialogProps>) {
  const { t } = useTranslation()
  const [fase, setFase] = useState<Fase>({ tipo: 'procesando' })
  const [subiendo, setSubiendo] = useState(false)
  const cancelado = useRef(false)

  useEffect(() => {
    cancelado.current = false
    const dormir = (ms: number) => new Promise<void>((ok) => { setTimeout(ok, ms) })
    const correr = async () => {
      try {
        const e = await encolarFondoBlanco(url)
        for (let i = 0; i < MAX_INTENTOS && !cancelado.current; i++) {
          await dormir(ESPERA_MS)
          if (cancelado.current) return
          const s = await estadoFondoBlanco(e.id)
          if (s.estado === 'LISTO' && s.imagen) { setFase({ tipo: 'listo', imagen: s.imagen }); return }
          if (s.estado === 'ERROR') { setFase({ tipo: 'error', clave: claveErrorFondoBlanco(s.codigo) }); return }
        }
        if (!cancelado.current) setFase({ tipo: 'error', clave: 'fondoBlancoNoDisponible' })
      } catch (err: unknown) {
        if (!cancelado.current) setFase({ tipo: 'error', clave: claveErrorFondoBlanco(codigoDeError(err)) })
      }
    }
    void correr()
    return () => { cancelado.current = true }
  }, [url])

  const usar = async () => {
    if (fase.tipo !== 'listo') return
    setSubiendo(true)
    try {
      await onUsar(fase.imagen)
    } catch {
      setFase({ tipo: 'error', clave: 'fondoBlancoError' })
      setSubiendo(false)
    }
  }

  return (
    <Modal open onClose={subiendo ? undefined : onCerrar} title={t('multiImagePicker.fondoBlancoTitulo')} size="lg" variante="clasica">
      <div className="grid grid-cols-2 gap-3">
        <figure className="flex flex-col gap-1">
          <img src={url} alt={t('multiImagePicker.fondoBlancoAntes')} className="aspect-square w-full rounded-xl border border-white/10 object-contain bg-black/20" />
          <figcaption className="text-center text-xs text-[#8e8e9a]">{t('multiImagePicker.fondoBlancoAntes')}</figcaption>
        </figure>
        <figure className="flex flex-col gap-1">
          <div className="flex aspect-square w-full items-center justify-center overflow-hidden rounded-xl border border-white/10 bg-white">
            {fase.tipo === 'listo' && (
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
        <button type="button" onClick={onCerrar} disabled={subiendo}
          className="rounded-xl border border-white/15 px-4 py-2 text-sm text-[#e8e8ed] hover:bg-white/5 disabled:opacity-50">
          {t('multiImagePicker.fondoBlancoDescartar')}
        </button>
        <button type="button" onClick={() => { void usar() }} disabled={fase.tipo !== 'listo' || subiendo}
          className="rounded-xl bg-[#4f7cff] px-4 py-2 text-sm font-medium text-white disabled:opacity-50">
          {subiendo ? t('multiImagePicker.fondoBlancoSubiendo') : t('multiImagePicker.fondoBlancoUsar')}
        </button>
      </div>
    </Modal>
  )
}
