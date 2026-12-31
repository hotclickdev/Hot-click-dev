import { useEffect, useState } from 'react'
import { productService } from '@/services/productService'
import { cargarMontosEnvio, cotizarZonaEnvio, type ZonaEnvio } from '@/config/montosEnvio'
import { destinoPendiente as calcularDestinoPendiente } from '@/pages/checkout/checkoutHelpers'
import { esDestinoGAMEstricto } from '@/pages/checkout/ubicacionesCR'
import type { Encargo } from '@/services/encargoService'
import {
  METODO_INICIAL,
  costoEnvioEncargo,
  metodoVigenteEncargo,
  opcionesEntregaEncargo,
  paqueteDelEncargo,
  requiereDireccionEncargo,
  totalEncargo,
  type EntregaEncargo,
  type ProductoEnvioEncargo,
} from './encargoEnvio'

/**
 * Estado de la entrega del pago de un encargo (H-80): lee la bodega del producto (retiro sí/no), el destino y el
 * método elegido, con las mismas reglas y montos que el checkout del carrito.
 */
export function useEntregaEncargo(encargo: Encargo | null, activo: boolean) {
  const [producto, setProducto] = useState<ProductoEnvioEncargo | null>(null)
  const [metodoBase, setMetodoBase] = useState(METODO_INICIAL)
  const [direccion, setDireccion] = useState('')
  const [destino, setDestino] = useState({ provincia: '', canton: '' })
  const [encomienda, setEncomienda] = useState('')
  const [zonaServidor, setZonaServidor] = useState<{ clave: string; zona: ZonaEnvio } | null>(null)
  const [, setMontosListos] = useState(0)

  const productoId = encargo?.productoId
  useEffect(() => {
    if (!activo || productoId == null) return
    let vivo = true
    productService.getById(productoId)
      .then(({ data }) => { if (vivo && data) setProducto(data as ProductoEnvioEncargo) })
      .catch(() => { /* sin producto: solo envío (sin retiro), que el servidor siempre acepta */ })
    return () => { vivo = false }
  }, [activo, productoId])

  useEffect(() => {
    if (activo) void cargarMontosEnvio().then(() => setMontosListos((n) => n + 1))
  }, [activo])

  const { provincia, canton } = destino
  const claveDestino = `${provincia}|${canton}`
  useEffect(() => {
    if (!provincia || !canton) return
    let vivo = true
    void cotizarZonaEnvio(provincia, canton).then((zona) => {
      if (vivo && zona) setZonaServidor({ clave: `${provincia}|${canton}`, zona })
    })
    return () => { vivo = false }
  }, [provincia, canton])

  const destinoGAM = zonaServidor?.clave === claveDestino ? zonaServidor.zona === 'GAM' : esDestinoGAMEstricto(provincia, canton)
  const pendiente = calcularDestinoPendiente(provincia, canton)
  const precio = encargo?.precioCotizado ?? 0
  const paquete = paqueteDelEncargo(precio, producto)
  const opciones = opcionesEntregaEncargo(paquete, destinoGAM, pendiente)
  const metodo = metodoVigenteEncargo(metodoBase, opciones, destinoGAM, pendiente)
  const entrega: EntregaEncargo = { metodoEnvio: metodo, direccion, provincia, canton, encomienda }

  return {
    paquete,
    metodo,
    entrega,
    destinoGAM,
    destinoPendiente: pendiente,
    necesitaDireccion: requiereDireccionEncargo(metodo),
    envioVaria: opciones.find((o) => o.value === metodo)?.varia ?? false,
    costoEnvio: costoEnvioEncargo(metodo),
    total: totalEncargo(precio, metodo),
    encomienda,
    setMetodo: setMetodoBase,
    setDireccion,
    setDestino: (p: string, c: string) => setDestino({ provincia: p, canton: c }),
    setEncomienda,
  }
}

export type EstadoEntregaEncargo = ReturnType<typeof useEntregaEncargo>
