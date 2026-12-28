import api from './api'

/** Identificación del titular (Ley 7472 y 8968). Viene del servidor: no vive en el repositorio. */
export type TitularLegal = { nombre: string; cedula: string; domicilio: string }

export const legalService = {
  titular: () => api.get<Partial<TitularLegal>>('/legal/titular'),
}
