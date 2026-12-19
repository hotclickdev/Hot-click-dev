import { useEffect, useState } from 'react'
import QRCode from 'qrcode'

/** Imagen del QR generada en el navegador: el secreto del 2FA nunca sale a un servicio de terceros. */
export default function QrLocal({ valor, alt, size = 192 }: { valor: string; alt: string; size?: number }) {
  const [src, setSrc] = useState<string | null>(null)
  useEffect(() => {
    let cancelado = false
    QRCode.toDataURL(valor, { width: size, margin: 2, color: { dark: '#000000', light: '#ffffff' } })
      .then((url) => { if (!cancelado) setSrc(url) })
      .catch(() => { if (!cancelado) setSrc(null) })
    return () => { cancelado = true }
  }, [valor, size])
  // Fondo blanco fijo: un QR necesita contraste propio, también en modo oscuro.
  if (!src) return <div className="animate-pulse rounded-xl" style={{ width: size, height: size, backgroundColor: 'var(--hc-border)' }} aria-hidden />
  return <img src={src} alt={alt} width={size} height={size} className="rounded-xl border" style={{ borderColor: 'var(--hc-border)' }} />
}

