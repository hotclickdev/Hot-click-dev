import type { TFunction } from 'i18next'
import { texto, type Fila } from './normalizar'

export type VistaTestimonio = { titulo: string; meta: string; cita: string }

/** H-81: en «Revisar», un testimonio pendiente muestra quién lo escribió y qué dice antes de decidir. */
export function vistaTestimonio(fila: Fila, t: TFunction): VistaTestimonio {
  const autor = texto(fila.nombreUsuario) || t('revisarTestimonio.autorAnonimo')
  const esResena = texto(fila.tipo).toUpperCase() === 'RESENA'
  const titulo = t(esResena ? 'revisarTestimonio.resenaDe' : 'revisarTestimonio.testimonioDe', { autor })
  const calificacion = typeof fila.calificacion === 'number' && fila.calificacion > 0
    ? t('revisarTestimonio.calificacion', { n: fila.calificacion })
    : ''
  const meta = [texto(fila.correoUsuario), texto(fila.productoNombre), calificacion].filter(Boolean).join(' · ')
  const cita = texto(fila.comentario) || t('revisarTestimonio.sinTexto')
  return { titulo, meta, cita }
}
