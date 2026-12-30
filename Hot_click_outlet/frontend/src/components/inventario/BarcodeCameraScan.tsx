import { useEffect, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { crearDetectorCamara } from './barcodeCameraDetector'
import { normalizarCodigoBarras } from './barcodeHid'
import { useFocusTrap } from '@/hooks/useFocusTrap'

type Props = {
  onScan: (codigo: string) => void
  onClose: () => void
  /** QR con URL/token: no se le quitan guiones ni espacios internos (solo trim). */
  crudo?: boolean
}

/** Claves i18n de los dos errores posibles; se traducen al pintar. */
const ERROR_CAMARA = 'admin.escaner.errorCamara'
const ERROR_DETECTOR = 'admin.escaner.errorDetector'

/**
 * Escape sobre esta pantalla cierra solo la cámara, sea cual sea la ventana que la montó; la capa de
 * abajo decide lo suyo aparte (una capa por tecla).
 */
export function escapeCierraCamara(tecla: string): boolean {
  return tecla === 'Escape'
}

/**
 * Cámara fullscreen: BarcodeDetector nativo (Chrome) o ZXing en Android sin API nativa.
 * Un solo código válido; callbacks vía ref para no reiniciar el stream.
 */
export default function BarcodeCameraScan({ onScan, onClose, crudo = false }: Props) {
  const { t } = useTranslation()
  const videoRef = useRef<HTMLVideoElement>(null)
  const raizRef = useRef<HTMLDivElement>(null)
  const [error, setError] = useState<string | null>(null)
  const streamRef = useRef<MediaStream | null>(null)
  const alive = useRef(true)
  const cerrado = useRef(false)
  const onScanRef = useRef(onScan)
  const onCloseRef = useRef(onClose)
  onScanRef.current = onScan
  onCloseRef.current = onClose

  useFocusTrap(raizRef, true, 'primero')

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (escapeCierraCamara(e.key)) onCloseRef.current()
    }
    document.addEventListener('keydown', onKey)
    return () => document.removeEventListener('keydown', onKey)
  }, [])

  useEffect(() => {
    alive.current = true
    cerrado.current = false
    let escaneo: { detener: () => void } | null = null

    function liberarCamara() {
      escaneo?.detener()
      escaneo = null
      streamRef.current?.getTracks().forEach((t) => t.stop())
      streamRef.current = null
    }

    async function iniciar() {
      try {
        const stream = await navigator.mediaDevices.getUserMedia({
          video: { facingMode: { ideal: 'environment' } },
          audio: false,
        })
        if (!alive.current) {
          stream.getTracks().forEach((t) => t.stop())
          return
        }
        streamRef.current = stream
        const video = videoRef.current
        if (!video) return
        video.srcObject = stream
        await video.play()

        escaneo = await crearDetectorCamara(video, {
          isAlive: () => alive.current && !cerrado.current,
          onRaw: (raw) => {
            if (cerrado.current) return
            const code = crudo ? (raw.trim() || null) : normalizarCodigoBarras(raw)
            if (!code) return
            cerrado.current = true
            liberarCamara()
            onScanRef.current(code)
            onCloseRef.current()
          },
        })
        if (!escaneo && alive.current) {
          liberarCamara()
          setError(ERROR_DETECTOR)
        }
      } catch {
        if (alive.current) {
          liberarCamara()
          setError(ERROR_CAMARA)
        }
      }
    }

    void iniciar()
    return () => {
      alive.current = false
      liberarCamara()
    }
  }, [crudo])

  return (
    <div
      ref={raizRef}
      tabIndex={-1}
      role="dialog"
      aria-modal="true"
      aria-label={t('admin.escaner.titulo')}
      className="fixed inset-0 z-50 flex flex-col"
      style={{ backgroundColor: '#000' }}
    >
      <div className="flex items-center justify-between p-3">
        <p className="text-sm text-white font-semibold">{t('admin.escaner.titulo')}</p>
        <button type="button" onClick={onClose} className="min-h-11 min-w-11 text-white text-sm px-3 py-1 rounded-lg"
          style={{ backgroundColor: 'rgba(255,255,255,0.15)' }}>
          {t('common.close')}
        </button>
      </div>
      {error ? (
        <p role="alert" className="text-center text-sm text-red-300 p-6">{t(error)}</p>
      ) : (
        <video ref={videoRef} className="flex-1 w-full object-cover" playsInline muted />
      )}
      <p className="text-center text-xs text-white/70 p-3">
        {t('admin.escaner.ayuda')}
      </p>
    </div>
  )
}
