import { asesorActivo, copilotoNegocioActivo } from '@/config/featureFlags'
import AbrirAsesor from '@/features/asesor/AbrirAsesor'
import { useSellerRuta } from './SellerPlanContext'
import ConsultasChat from './ConsultasChat'
import ConsultasMuyPronto from './ConsultasMuyPronto'

/**
 * Consultas con Hot (PyME / Negocio Plus). Con `VITE_FF_COPILOTO_NEGOCIO` apagada muestra «muy pronto»:
 * nunca una conversación con cifras inventadas. Con `VITE_FF_ASESOR` encendida, el enlace viejo abre el Asesor.
 */
export default function ConsultasPage() {
  const ruta = useSellerRuta()
  if (asesorActivo()) return <AbrirAsesor inicio={ruta()} />
  return copilotoNegocioActivo() ? <ConsultasChat volverA={ruta('opciones')} /> : <ConsultasMuyPronto volverA={ruta('opciones')} />
}
