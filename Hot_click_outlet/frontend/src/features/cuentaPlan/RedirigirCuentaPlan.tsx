import { Navigate, useLocation } from 'react-router-dom'
import { pestanaDeRutaVieja, rutaCuentaConPestana } from './cuentaPlanPestanas'

/**
 * Rutas viejas «Mi dinero» (`cobro`) y «Tu plan» (`plan`): llevan a la pestaña de «Mi dinero y plan» conservando
 * los parámetros del enlace (correos y avisos traen `?plan=PYME` o `?tab=factura`). Con `replace` el «atrás» no vuelve al alias.
 */
export default function RedirigirCuentaPlan({ base, origen }: Readonly<{ base: string; origen: 'cobro' | 'plan' }>) {
  const { search } = useLocation()
  const params = new URLSearchParams(search)
  return <Navigate to={rutaCuentaConPestana(base, pestanaDeRutaVieja(origen, params), params)} replace />
}
