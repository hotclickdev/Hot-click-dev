import { direccionEntregaObligatoria } from './ubicacionEntrega'
import type { RecoleccionCreatePayload } from './recoleccionTipos'
import type { PasoFormulario } from '@/prototipo/compartido/formularioPorPasosHelpers'
import type { PuntoMapa } from '@/utils/mapaGoogle'

export const PASOS_RECOLECCION: readonly PasoFormulario[] = [
  { id: 'pickup', titulo: 'Dónde pasamos a buscar' },
  { id: 'entrega', titulo: 'Entrega a tu cliente' },
  { id: 'notas', titulo: 'Notas', opcional: true },
]

export function validarPasoRecoleccion(
  paso: number,
  form: RecoleccionCreatePayload,
  puntoEntrega: PuntoMapa | null = null,
): string | null {
  const id = PASOS_RECOLECCION[paso]?.id
  if (id === 'pickup') {
    if (!form.direccionRecoleccion.trim() || !form.contactoRecoleccion.trim() || !form.telefonoRecoleccion.trim()) {
      return 'Completá dirección, contacto y teléfono de recolección.'
    }
  }
  if (id === 'entrega') {
    if (direccionEntregaObligatoria(puntoEntrega) && !form.direccionEntrega.trim()) {
      return 'Completá dirección, nombre y teléfono del cliente, o marcá la ubicación en el mapa.'
    }
    if (!form.contactoEntrega.trim() || !form.telefonoEntrega.trim()) {
      return 'Completá dirección, nombre y teléfono del cliente.'
    }
  }
  return null
}
