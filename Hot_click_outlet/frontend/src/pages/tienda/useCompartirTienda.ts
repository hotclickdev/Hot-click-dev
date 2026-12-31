import { useCallback } from 'react'
import { useTranslation } from 'react-i18next'
import { useToast } from '@/components/ui/Toast'

/** Comparte el enlace de la tienda: hoja del sistema si existe, si no lo copia al portapapeles. */
export function useCompartirTienda(nombre: string) {
  const toast = useToast()
  const { t } = useTranslation()

  return useCallback(async () => {
    const url = window.location.href
    if (navigator.share) {
      try {
        await navigator.share({ title: nombre, url })
        return
      } catch (err) {
        // AbortError: la persona cerró la hoja. InvalidStateError: ya hay una hoja abierta.
        const evento = err as { name?: string } | null
        if (evento?.name === 'AbortError' || evento?.name === 'InvalidStateError') return
        // Otro fallo de la hoja (p. ej. NotAllowedError): copiar el enlace como respaldo.
      }
    }
    if (!navigator.clipboard) {
      toast({ message: t('tienda.enlaceError'), type: 'error' })
      return
    }
    try {
      await navigator.clipboard.writeText(url)
      toast({ message: t('tienda.enlaceCopiado'), type: 'success' })
    } catch {
      toast({ message: t('tienda.enlaceError'), type: 'error' })
    }
  }, [nombre, toast, t])
}
