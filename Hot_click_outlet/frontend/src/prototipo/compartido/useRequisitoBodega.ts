import { useEffect, useState } from 'react'
import { cargarBodegasVendedor } from './bodegasVendedorApi'
import { estadoRequisitoBodega, type EstadoRequisitoBodega } from './requisitoBodega'

/** Cuántas bodegas tiene el negocio; si la consulta falla queda en «cargando» y no se bloquea nada. */
export function useRequisitoBodega(): EstadoRequisitoBodega {
  const [cantidad, setCantidad] = useState<number | null>(null)
  useEffect(() => {
    let vivo = true
    cargarBodegasVendedor()
      .then((lista) => { if (vivo) setCantidad(lista.length) })
      .catch(() => { /* sin dato no se bloquea: el servidor valida igual */ })
    return () => { vivo = false }
  }, [])
  return estadoRequisitoBodega(cantidad)
}
