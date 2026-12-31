import { useEffect, useRef } from 'react'
import { useNavigate } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import useAuthStore from '@/store/authStore'
import { cerrarSesionCompleta } from '@/services/cerrarSesion'
import { useToast } from '@/components/ui/Toast'

/**
 * Cierre de sesión de Mi cuenta (menú lateral y pantalla Datos y seguridad). Mismo patrón que `/perfil`:
 * la sesión local se limpia al desmontar, tras navegar; si se limpiara antes, la ruta protegida
 * redirigiría a /login con retorno a la pantalla actual.
 */
export function useCerrarSesionCuenta(): () => void {
  const navigate = useNavigate()
  const toast = useToast()
  const { t } = useTranslation()
  const logout = useAuthStore((s) => s.logout)

  const cerrandoSesion = useRef(false)
  useEffect(() => () => { if (cerrandoSesion.current) logout() }, [logout])

  return () => {
    // Revoca con el Bearer capturado y espera; el logout local corre al desmontar (cerrandoSesion), tras navegar.
    void cerrarSesionCompleta({
      token: useAuthStore.getState().token,
      cerrarLocal: () => { cerrandoSesion.current = true },
      avisar: () => toast({ message: t('profile.loggedOut'), type: 'info' }),
      navegar: (d) => navigate(d, { replace: true }),
      destino: '/',
    })
  }
}
