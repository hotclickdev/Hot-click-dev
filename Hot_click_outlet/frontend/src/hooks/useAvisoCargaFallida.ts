import { useEffect } from 'react'
import { useTranslation } from 'react-i18next'
import { useToast } from '@/components/ui/Toast'

/** El usuario abrió una pieza que no se pudo bajar: se da por cerrada y se le ofrece recargar. `cerrar` debe ser fija. */
export function useAvisoCargaFallida(abiertoSinModulo: boolean, cerrar: () => void) {
  const { t } = useTranslation()
  const toast = useToast()
  useEffect(() => {
    if (!abiertoSinModulo) return
    cerrar()
    toast({ message: t('common.error'), type: 'warning', seCierraSolo: true, accion: { label: t('common.retry'), onClick: () => globalThis.location.reload() } })
  }, [abiertoSinModulo, cerrar, toast, t])
}
