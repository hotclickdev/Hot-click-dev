import { useEffect, useRef, useState, type ChangeEvent } from 'react'
import { testimonioService } from '@/services/testimonioService'
import { useToast } from '@/components/ui/Toast'
import { mensajeErrorApi, textoCampoApi } from './perfilHelpers'
import { crearSubidaVigente } from './subidaVigente'

type ToastFn = ReturnType<typeof useToast>

export default function useImageUpload(toast: ToastFn) {
  const [imagenUrl, setImagenUrl] = useState<string | null>(null)
  const [preview, setPreview] = useState<string | null>(null)
  const [uploading, setUploading] = useState(false)
  const subida = useRef(crearSubidaVigente())
  const urlPreview = useRef<string | null>(null)

  const soltarPreview = () => {
    if (urlPreview.current) {
      URL.revokeObjectURL(urlPreview.current)
      urlPreview.current = null
    }
  }

  const handleFile = async (e: ChangeEvent<HTMLInputElement>) => {
    const input = e.target
    const file = input.files?.[0]
    input.value = ''
    if (!file) return
    const turno = subida.current.iniciar()
    soltarPreview()
    const url = URL.createObjectURL(file)
    urlPreview.current = url
    setPreview(url)
    setImagenUrl(null)
    setUploading(true)
    try {
      const fd = new FormData()
      fd.append('file', file)
      const { data } = await testimonioService.subirImagen(fd)
      if (!subida.current.esVigente(turno)) return
      const urlImagen = textoCampoApi(data, 'url') ?? null
      if (!urlImagen) throw new Error('No se recibió URL de la imagen')
      setImagenUrl(urlImagen)
    } catch (err: unknown) {
      if (!subida.current.esVigente(turno)) return
      const msg = mensajeErrorApi(err) ?? (err instanceof Error ? err.message : undefined)
      toast({ message: typeof msg === 'string' ? msg : 'Error al subir la imagen.', type: 'error' })
      soltarPreview()
      setPreview(null)
    } finally {
      if (subida.current.esVigente(turno)) setUploading(false)
    }
  }

  const reset = () => {
    subida.current.invalidar()
    soltarPreview()
    setImagenUrl(null)
    setPreview(null)
    setUploading(false)
  }

  useEffect(() => () => { subida.current.invalidar(); soltarPreview() }, [])

  return { imagenUrl, preview, uploading, handleFile, reset }
}
