import { useEffect, useState } from 'react'
import api from '@/services/api'

type Cargada = { src: string; url: string | null; fallo: boolean }

/**
 * Muestra una imagen que vive en el bucket privado y se lee por la API con el token
 * (fotos de referencia de encargos, cola del filtro de imágenes). Un `<img src>` directo no
 * manda el encabezado Authorization, así que se baja como blob y se usa una URL local.
 * Si la ruta no es de la API (fotos públicas viejas), se usa tal cual.
 */
export default function ImagenPrivada({ src, alt, className }: Readonly<{
  src: string
  alt: string
  className?: string
}>) {
  const privada = src.startsWith('/api/')
  const [cargada, setCargada] = useState<Cargada | null>(null)

  useEffect(() => {
    if (!privada) return undefined
    let local: string | null = null
    let vivo = true
    api.get<Blob>(src.replace(/^\/api/, ''), { responseType: 'blob' })
      .then((r) => {
        if (!vivo) return
        local = URL.createObjectURL(r.data)
        setCargada({ src, url: local, fallo: false })
      })
      .catch(() => { if (vivo) setCargada({ src, url: null, fallo: true }) })
    return () => {
      vivo = false
      if (local) URL.revokeObjectURL(local)
    }
  }, [src, privada])

  if (!privada) return <img src={src} alt={alt} className={className} loading="lazy" decoding="async" />
  const actual = cargada?.src === src ? cargada : null
  if (actual?.fallo) {
    return <span role="img" aria-label={alt || 'Imagen no disponible'} className={`${className ?? ''} grid place-items-center bg-hc-n-100 text-[10px] text-hc-n-600`}>Sin foto</span>
  }
  if (!actual?.url) return <span aria-hidden="true" className={`${className ?? ''} animate-pulse bg-hc-n-100`} />
  return <img src={actual.url} alt={alt} className={className} decoding="async" />
}
