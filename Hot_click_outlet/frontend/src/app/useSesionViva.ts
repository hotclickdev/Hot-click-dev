import { useEffect, useState } from 'react'
import useAuthStore from '@/store/authStore'
import { isTokenAlive } from '@/utils/authToken'
import { renovarSesionGuardada } from '@/services/renovarSesion'

/**
 * Para las guardas de ruta: un access token vencido no es «sin sesión» hasta intentar renovarlo con la cookie.
 * Una pantalla que ya estaba abierta no se desmonta mientras se renueva (la caja no pierde la venta).
 */
export function useSesionViva(): 'viva' | 'renovando' | 'sin-sesion' {
  const token = useAuthStore((s) => s.token)
  const viva = isTokenAlive(token)
  const [entro, setEntro] = useState(viva)
  // Un solo intento fallido por guarda: sin esto, un reloj adelantado renovaría en bucle.
  const [fallo, setFallo] = useState(false)
  if (viva && !entro) setEntro(true)
  const renovar = Boolean(token) && !viva && !fallo

  useEffect(() => {
    if (!renovar) return
    void renovarSesionGuardada().then(() => {
      if (!isTokenAlive(useAuthStore.getState().token)) setFallo(true)
    })
  }, [renovar, token])

  if (viva) return 'viva'
  if (!renovar) return 'sin-sesion'
  return entro ? 'viva' : 'renovando'
}
