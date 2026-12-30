import { useCallback, useEffect, useRef, useState } from 'react'
import { direccionDePunto, type ClaveErrorDireccion, type DireccionPunto } from './direccionInversa'
import type { PuntoBodega } from './mapaBodegaHelpers'

/** Claves i18n (admin.vendedor.bodega.*) del aviso que acompaña a provincia, cantón y distrito. */
export type EstadoDireccion = 'direccionBuscando' | 'direccionLista' | 'direccionParcial' | ClaveErrorDireccion

/** Busca la dirección de un punto; solo cuenta la última búsqueda y se puede cancelar. */
export function useDireccionDePunto(onDireccion: (direccion: DireccionPunto) => void) {
  const [estado, setEstado] = useState<EstadoDireccion | null>(null)
  const enCurso = useRef<AbortController | null>(null)

  useEffect(() => () => enCurso.current?.abort(), [])

  const cancelar = useCallback(() => {
    enCurso.current?.abort()
    enCurso.current = null
    setEstado(null)
  }, [])

  async function buscar(punto: PuntoBodega) {
    enCurso.current?.abort()
    const control = new AbortController()
    enCurso.current = control
    setEstado('direccionBuscando')
    const r = await direccionDePunto(punto, control.signal)
    if (control.signal.aborted) return
    if ('error' in r) {
      setEstado(r.error)
      return
    }
    onDireccion(r.direccion)
    setEstado(r.direccion.canton && r.direccion.distrito ? 'direccionLista' : 'direccionParcial')
  }

  return { estado, buscar, cancelar }
}
