import { useEffect } from 'react'
import { useLocation } from 'react-router-dom'
import { RUTA_LANDING_NEGOCIOS } from '@/utils/emprendimientoRutas'

/**
 * /vender, /planes, /emprende, /para-pymes y /negocio-plus-plan se retiraron. El servidor ya responde 301;
 * esto cubre a quien llega navegando dentro de la app. Carga completa porque la landing no es de la SPA.
 */
export default function IrALandingNegocios() {
  const { search, hash } = useLocation()
  useEffect(() => {
    window.location.replace(`${RUTA_LANDING_NEGOCIOS}${search}${hash}`)
  }, [search, hash])
  return null
}
