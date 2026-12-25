import ConsultasMuyPronto from '@/prototipo/compartido/ConsultasMuyPronto'
import { RUTA_EMPRENDEDOR } from '../constants'

/** Consultas con Hot para Emprendedor: sin datos de demo ni chat falso; el estado es «muy pronto». */
export default function ConsultasHotPage() {
  return <ConsultasMuyPronto volverA={`${RUTA_EMPRENDEDOR}/opciones`} />
}
