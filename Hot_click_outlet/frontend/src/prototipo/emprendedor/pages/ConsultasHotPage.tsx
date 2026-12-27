import { asesorActivo } from '@/config/featureFlags'
import AbrirAsesor from '@/features/asesor/AbrirAsesor'
import ConsultasMuyPronto from '@/prototipo/compartido/ConsultasMuyPronto'
import { RUTA_EMPRENDEDOR } from '../constants'

/** Consultas con Hot para Emprendedor: sin datos de demo ni chat falso; el estado es «muy pronto». Con el Asesor encendido, lo abre. */
export default function ConsultasHotPage() {
  if (asesorActivo()) return <AbrirAsesor inicio={RUTA_EMPRENDEDOR} />
  return <ConsultasMuyPronto volverA={`${RUTA_EMPRENDEDOR}/opciones`} />
}
