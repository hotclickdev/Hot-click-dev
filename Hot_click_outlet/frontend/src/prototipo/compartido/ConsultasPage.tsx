import { copilotoNegocioActivo } from '@/config/featureFlags'
import { useSellerRuta } from './SellerPlanContext'
import ConsultasChat from './ConsultasChat'
import ConsultasMuyPronto from './ConsultasMuyPronto'

/**
 * Consultas con Hot (PyME / Negocio Plus). Con `VITE_FF_COPILOTO_NEGOCIO` apagada muestra «muy pronto»:
 * nunca una conversación con cifras inventadas.
 */
export default function ConsultasPage() {
  const ruta = useSellerRuta()
  return copilotoNegocioActivo() ? <ConsultasChat volverA={ruta('opciones')} /> : <ConsultasMuyPronto volverA={ruta('opciones')} />
}
