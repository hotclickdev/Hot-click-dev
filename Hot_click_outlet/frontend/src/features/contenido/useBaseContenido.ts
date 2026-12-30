import { useLocation } from 'react-router-dom'

/** Prefijo del panel donde se montó «Contenido» (por ejemplo /emprendedor), sin barra final. */
export function baseDeContenido(pathname: string): string {
  const i = pathname.indexOf('/contenido')
  return i >= 0 ? pathname.slice(0, i) : ''
}

export function useBaseContenido(): string {
  return baseDeContenido(useLocation().pathname)
}
