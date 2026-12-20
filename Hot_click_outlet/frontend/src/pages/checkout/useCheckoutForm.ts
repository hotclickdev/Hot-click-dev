import { useState, useRef, useMemo, useEffect, useCallback, type Dispatch, type SetStateAction } from 'react'
import { useSearchParams } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import useAuthStore from '@/store/authStore'
import { tipoSinpeInicial } from '@/utils/sinpeOnvo'
import usePedidoExtrasStore from '@/store/pedidoExtrasStore'
import { adminService } from '@/services/orderService'
import { paymentService } from '@/services/paymentService'
import {
  PAQUETE_SIN_BODEGA,
  METODO_ENVIO_PROPIO,
  bodegaRetiroDePaquete,
  bodegaRetiroDesdeItems,
  costoEnvioPaquete,
  destinoPendiente as calcularDestinoPendiente,
  metodoPorDefecto,
  metodosEnvioSegunDestino,
  opcionesEnvio,
  paquetesDesdeItems,
  validateAddress as mensajeDireccion,
  validateGuestEmail as mensajeEmailInvitado,
  validatePhone as mensajeTelefono,
} from './checkoutHelpers'
import { useEnvioPropioVigente } from './useEnvioPropioVigente'
import { direccionCompleta, esDestinoGAMEstricto } from './ubicacionesCR'
import { cargarMontosEnvio, cotizarZonaEnvio, type ZonaEnvio } from '@/config/montosEnvio'
import { pasoDesdeQuery, type OpcionesPaso } from './pasosCheckoutHelpers'
import { BACKOFF_CONFIG_PAGO_MS, metodoPagoPrincipal, sinpeDestinoDesdeConfig, sinpeManualDesdeConfig, tarjetaOnvoDesdeConfig, type EstadoConfigPago } from './pagoPrincipal'
import type { BodegaRetiro, ItemCheckout, OpcionEnvio, PaqueteCheckout } from './checkoutHelpers'

type UseCheckoutFormParams = {
  items: ItemCheckout[]
  total: () => number
}

export type CheckoutFormState = {
  bodegaRetiro: BodegaRetiro | null
  SHIPPING_OPTIONS: OpcionEnvio[]
  metodoEnvio: string
  setMetodoEnvio: (value: string) => void
  /** Un paquete = productos de una misma bodega/vendedor. Longitud 1 = carrito de un solo vendedor. */
  paquetes: PaqueteCheckout[]
  metodoEnvioPorPaquete: Record<string, string>
  setMetodoEnvioPaquete: (bodegaId: string, value: string) => void
  /** Nombre de la encomienda que eligió el comprador, por paquete (solo ENCOMIENDA_PROPIA). */
  encomiendaPorPaquete: Record<string, string>
  setEncomiendaPaquete: (bodegaId: string, nombre: string) => void
  /** true si algún paquete necesita dirección de entrega (no todos van a retiro en tienda). */
  necesitaDireccion: boolean
  /** true si algún paquete usa un método cuyo costo no cobra HotClick (ej. encomienda) — el total mostrado no lo incluye. */
  envioVaria: boolean
  /** Paso del checkout móvil (1 datos, 2 entrega, 3 pago). Vive aquí para sobrevivir a la pantalla de carga del pago. */
  paso: number
  /** Cambia `?paso=` (R3): agrega al historial salvo `reemplazar`. */
  setPaso: (paso: number, opciones?: OpcionesPaso) => void
  metodoPago: string
  contraEntregaHabilitada: boolean
  sinpeManualHabilitado: boolean
  /** Destino SINPE de ONVO publicado por /public/checkout-config ('' = no disponible). */
  sinpeDestino: string
  tarjetaOnvoHabilitada: boolean
  /** F1-005: estado de /public/checkout-config; solo `lista` permite mostrar métodos y pagar. */
  configEstado: EstadoConfigPago
  reintentarConfig: () => void
  setMetodoPago: Dispatch<SetStateAction<string>>
  notas: string
  setNotas: (value: string) => void
  sinpeNombre: string
  setSinpeNombre: Dispatch<SetStateAction<string>>
  sinpeCedula: string
  setSinpeCedula: Dispatch<SetStateAction<string>>
  sinpeTelefono: string
  setSinpeTelefono: Dispatch<SetStateAction<string>>
  sinpeTipoIdentificacion: number
  setSinpeTipoIdentificacion: Dispatch<SetStateAction<number>>
  sinpeEmail: string
  setSinpeEmail: Dispatch<SetStateAction<string>>
  sinpeNombreErr: string
  setSinpeNombreErr: Dispatch<SetStateAction<string>>
  sinpeCedulaErr: string
  setSinpeCedulaErr: Dispatch<SetStateAction<string>>
  telefono: string
  setTelefono: Dispatch<SetStateAction<string>>
  telefonoError: string
  setTelefonoError: Dispatch<SetStateAction<string>>
  telefonoDirty: boolean
  setTelefonoDirty: Dispatch<SetStateAction<boolean>>
  /** Señas exactas. La dirección completa del pedido es `direccionPedido`. */
  direccion: string
  setDireccion: Dispatch<SetStateAction<string>>
  provincia: string
  /** Destino dentro del GAM: define cuál de los dos envíos normales se ofrece. */
  destinoGAM: boolean
  /** H-89: falta provincia o cantón; el envío se muestra con la tarifa del GAM y «Se calcula con tu dirección». */
  destinoPendiente: boolean
  setProvincia: (value: string) => void
  canton: string
  setCanton: (value: string) => void
  distrito: string
  setDistrito: Dispatch<SetStateAction<string>>
  direccionPedido: string
  direccionError: string
  setDireccionError: Dispatch<SetStateAction<string>>
  direccionDirty: boolean
  setDireccionDirty: Dispatch<SetStateAction<boolean>>
  guestEmail: string
  setGuestEmail: Dispatch<SetStateAction<string>>
  guestEmailError: string
  setGuestEmailError: Dispatch<SetStateAction<string>>
  guestEmailDirty: boolean
  setGuestEmailDirty: Dispatch<SetStateAction<boolean>>
  guestPhone: string
  setGuestPhone: Dispatch<SetStateAction<string>>
  guestPhoneError: string
  setGuestPhoneError: Dispatch<SetStateAction<string>>
  guestPhoneDirty: boolean
  setGuestPhoneDirty: Dispatch<SetStateAction<boolean>>
  aceptaDatos: boolean
  setAceptaDatos: Dispatch<SetStateAction<boolean>>
  validatePhone: (v: string) => string
  validateAddress: (v: string) => string
  validateGuestEmail: (v: string) => string
  costoEnvio: number
  subtotalCart: number
  totalFinal: number
}

/**
 * Estado local, validaciones de campos y totales del checkout.
 */
export function useCheckoutForm({ items, total }: UseCheckoutFormParams): CheckoutFormState {
  const { t } = useTranslation()

  const paquetesCarrito = useMemo(() => paquetesDesdeItems(items), [items])
  // La tarifa del envío propio puede haber cambiado desde que se agregó al carrito: se revalida con el servidor.
  const paquetes = useEnvioPropioVigente(paquetesCarrito)
  // Único paquete: comportamiento idéntico al carrito de un solo vendedor de siempre.
  const bodegaRetiro = paquetes.length === 1 ? bodegaRetiroDePaquete(paquetes[0]) : bodegaRetiroDesdeItems(items)
  const SHIPPING_OPTIONS = opcionesEnvio(bodegaRetiro)

  // Destino: define cuál de los dos envíos normales se ofrece (dentro o fuera del GAM, Figma 37:1689).
  const [provincia, setProvinciaState] = useState('')
  const [canton, setCantonState] = useState('')
  const [distrito, setDistrito] = useState('')
  // QA7-D1: la zona la decide el servidor (misma regla que el cobro); mientras responde, la regla estricta
  // local (sin destino = fuera del GAM), nunca un GAM supuesto que después se cobra como fuera del GAM.
  const [zonaServidor, setZonaServidor] = useState<{ clave: string; zona: ZonaEnvio } | null>(null)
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
  // A-2: montos que configuró el ADMIN; el re-render muestra los nuevos apenas llegan.
  const [, setMontosListos] = useState(0)
  useEffect(() => { void cargarMontosEnvio().then(() => setMontosListos((n) => n + 1)) }, [])
  function setProvincia(value: string) {
    setProvinciaState(value)
    setCantonState('')
    setDistrito('')
  }
  function setCanton(value: string) {
    setCantonState(value)
    setDistrito('')
  }

  const elegidoPorUsuario = useRef(new Set<string>())
  const [metodoEnvioBase, setMetodoEnvioPorPaqueteState] = useState<Record<string, string>>({})
  // H-89: sin dirección todavía, la tarifa normal del GAM (la del carrito), no la de fuera del GAM.
  const destinoPendiente = calcularDestinoPendiente(provincia, canton)
  const metodoEnvioPorPaquete = useMemo(
    () => metodosEnvioSegunDestino(metodoEnvioBase, destinoGAM, destinoPendiente),
    [metodoEnvioBase, destinoGAM, destinoPendiente],
  )
  // Abre con SINPE Móvil (pasarela). Sin SINPE manual con comprobante.
  const [metodoPago, setMetodoPago] = useState<string>(metodoPagoPrincipal)
  const [contraEntregaHabilitada, setContraEntregaHabilitada] = useState(false)
  const [sinpeManualHabilitado, setSinpeManualHabilitado] = useState(false)
  const [tarjetaOnvoHabilitada, setTarjetaOnvoHabilitada] = useState(false)
  const [sinpeDestino, setSinpeDestino] = useState('')
  // F1-005: la config pública decide qué métodos existen; hasta tenerla no se muestra «Próximamente» ni se paga.
  const [configEstado, setConfigEstado] = useState<EstadoConfigPago>('cargando')
  const [configIntento, setConfigIntento] = useState(0)
  const reintentarConfig = useCallback(() => {
    setConfigEstado('cargando')
    setConfigIntento((n) => n + 1)
  }, [])
  useEffect(() => {
    let vivo = true
    let temporizador: ReturnType<typeof setTimeout> | undefined
    const intentar = (n: number) => {
      paymentService.getCheckoutConfig()
        .then(({ data }) => {
          if (!vivo) return
          setContraEntregaHabilitada(data?.contraEntregaNormal === true)
          setSinpeManualHabilitado(sinpeManualDesdeConfig(data))
          setTarjetaOnvoHabilitada(tarjetaOnvoDesdeConfig(data))
          setSinpeDestino(sinpeDestinoDesdeConfig(data))
          setConfigEstado('lista')
        })
        .catch(() => {
          if (!vivo) return
          // Fail-closed: ningún método queda habilitado. Backoff corto y, agotados los intentos, error con «Reintentar».
          if (n < BACKOFF_CONFIG_PAGO_MS.length) temporizador = setTimeout(() => intentar(n + 1), BACKOFF_CONFIG_PAGO_MS[n])
          else setConfigEstado('error')
        })
    }
    intentar(0)
    return () => { vivo = false; if (temporizador) clearTimeout(temporizador) }
  }, [configIntento])
  // R3: el paso del checkout móvil vive en `?paso=`; el guard de CheckoutLayout impide saltar pasos.
  const [searchParams, setSearchParams] = useSearchParams()
  const paso = pasoDesdeQuery(searchParams.get('paso'))
  const setPaso = useCallback((nuevo: number, opciones?: OpcionesPaso) => {
    setSearchParams((prev) => {
      const sig = new URLSearchParams(prev)
      sig.set('paso', String(pasoDesdeQuery(String(nuevo))))
      return sig
    }, { replace: opciones?.reemplazar ?? false })
  }, [setSearchParams])

  useEffect(() => {
    setMetodoEnvioPorPaqueteState((prev) => {
      const next: Record<string, string> = {}
      for (const p of paquetes) {
        const opciones = opcionesEnvio(bodegaRetiroDePaquete(p), p.envioPropio)
        const actual = prev[p.bodegaId]
        // Por defecto, el envío estándar; el rápido (₡5.000) solo si el comprador lo eligió en esta pantalla.
        const vigente = actual && opciones.some((o) => o.value === actual)
          && (actual !== 'ENVIO_RAPIDO' || elegidoPorUsuario.current.has(p.bodegaId))
        next[p.bodegaId] = vigente ? actual : metodoPorDefecto(p)
      }
      return next
    })
  }, [items, paquetes])

  const [encomiendaPorPaquete, setEncomiendaPorPaquete] = useState<Record<string, string>>({})
  function setEncomiendaPaquete(bodegaId: string, nombre: string) {
    setEncomiendaPorPaquete((prev) => ({ ...prev, [bodegaId]: nombre }))
  }

  function setMetodoEnvioPaquete(bodegaId: string, value: string) {
    elegidoPorUsuario.current.add(bodegaId)
    setMetodoEnvioPorPaqueteState((prev) => ({ ...prev, [bodegaId]: value }))
  }

  const bodegaPrincipalId = paquetes[0]?.bodegaId ?? PAQUETE_SIN_BODEGA
  const metodoEnvio = metodoEnvioPorPaquete[bodegaPrincipalId] ?? (paquetes[0] ? metodoPorDefecto(paquetes[0]) : 'ENVIO_NORMAL_GAM')
  function setMetodoEnvio(value: string) {
    setMetodoEnvioPaquete(bodegaPrincipalId, value)
  }

  const necesitaDireccion = paquetes.some((p) => {
    const opciones = opcionesEnvio(bodegaRetiroDePaquete(p), p.envioPropio)
    return opciones.find((o) => o.value === metodoEnvioPorPaquete[p.bodegaId])?.needsAddress ?? false
  })

  // Encomienda cuesta 0 en el pago de HotClick (la empresa de transporte cobra directo al recibir) —
  // el total del checkout no debe leerse como "envío gratis" cuando en realidad el costo varía y lo paga el cliente aparte.
  const envioVaria = paquetes.some((p) => {
    const opciones = opcionesEnvio(bodegaRetiroDePaquete(p), p.envioPropio)
    return opciones.find((o) => o.value === metodoEnvioPorPaquete[p.bodegaId])?.varia ?? false
  })

  function validatePhone(v: string) {
    return mensajeTelefono(v, t)
  }
  function validateAddress(v: string) {
    return mensajeDireccion(v, t)
  }
  function validateGuestEmail(v: string) {
    return mensajeEmailInvitado(v, t)
  }

  // Las notas viven en el store compartido con el carrito (Figma 51:1820).
  const { notas, setNotas } = usePedidoExtrasStore()

  // Con sesión el nombre arranca con el de la cuenta (se puede corregir en «Tus datos»).
  const nombreCuenta = useAuthStore((s) => s.userName)
  const [sinpeNombre, setSinpeNombre] = useState(() => nombreCuenta ?? '')
  const [sinpeCedula, setSinpeCedula] = useState('')
  const [sinpeTelefono, setSinpeTelefono] = useState('')
  // Cuenta empresa arranca con tipo 3 (cédula jurídica); el resto con 0 (física nacional).
  const empresaCuenta = useAuthStore((s) => s.empresaId)
  const [sinpeTipoIdentificacion, setSinpeTipoIdentificacion] = useState<number>(() => tipoSinpeInicial(empresaCuenta != null))
  const [sinpeEmail, setSinpeEmail] = useState('')
  const [sinpeNombreErr, setSinpeNombreErr] = useState('')
  const [sinpeCedulaErr, setSinpeCedulaErr] = useState('')


  const [telefono, setTelefono] = useState('')
  const [telefonoError, setTelefonoError] = useState('')
  const [telefonoDirty, setTelefonoDirty] = useState(false)
  const [direccion, setDireccion] = useState('')
  const [direccionError, setDireccionError] = useState('')
  const [direccionDirty, setDireccionDirty] = useState(false)

  const userId = useAuthStore((s) => s.userId)
  const authToken = useAuthStore((s) => s.token)
  useEffect(() => {
    if (!authToken || !userId) return
    let cancelado = false
    adminService.getUsuario(userId).then(({ data }) => {
      if (cancelado) return
      const usuario = (data as { data?: { telefono?: string } })?.data
      if (usuario?.telefono) {
        // Solo completa si el usuario todavía no escribió nada (no pisa su input).
        setTelefono((prev) => prev || usuario.telefono || '')
      }
    }).catch(() => { /* prellenado best-effort; el campo queda vacío y editable */ })
    return () => { cancelado = true }
  }, [authToken, userId])

  const [guestEmail, setGuestEmail] = useState('')
  const [guestEmailError, setGuestEmailError] = useState('')
  const [guestEmailDirty, setGuestEmailDirty] = useState(false)
  const [guestPhone, setGuestPhone] = useState('')
  const [guestPhoneError, setGuestPhoneError] = useState('')
  const [guestPhoneDirty, setGuestPhoneDirty] = useState(false)

  const [aceptaDatos, setAceptaDatos] = useState(false)

  // MED-3 Auditor 3 (b): un envío por negocio (el más caro de sus bodegas), igual que `CheckoutGrupoFactory`.
  const costoEnvio = envioPorNegocio(paquetes, metodoEnvioPorPaquete)
  const subtotalCart = total()
  const totalFinal = subtotalCart + costoEnvio

  return {
    bodegaRetiro,
    SHIPPING_OPTIONS,
    metodoEnvio,
    setMetodoEnvio,
    paquetes,
    metodoEnvioPorPaquete,
    setMetodoEnvioPaquete,
    encomiendaPorPaquete,
    setEncomiendaPaquete,
    necesitaDireccion,
    envioVaria,
    paso,
    setPaso,
    metodoPago,
    setMetodoPago,
    contraEntregaHabilitada,
    sinpeManualHabilitado,
    sinpeDestino,
    tarjetaOnvoHabilitada,
    configEstado,
    reintentarConfig,
    notas,
    setNotas,
    sinpeNombre,
    setSinpeNombre,
    sinpeCedula,
    setSinpeCedula,
    sinpeTelefono,
    setSinpeTelefono,
    sinpeTipoIdentificacion,
    setSinpeTipoIdentificacion,
    sinpeEmail,
    setSinpeEmail,
    sinpeNombreErr,
    setSinpeNombreErr,
    sinpeCedulaErr,
    setSinpeCedulaErr,
    telefono,
    setTelefono,
    telefonoError,
    setTelefonoError,
    telefonoDirty,
    setTelefonoDirty,
    direccion,
    setDireccion,
    provincia,
    destinoGAM,
    destinoPendiente,
    setProvincia,
    canton,
    setCanton,
    distrito,
    setDistrito,
    direccionPedido: direccionCompleta(direccion, canton, provincia, distrito),
    direccionError,
    setDireccionError,
    direccionDirty,
    setDireccionDirty,
    guestEmail,
    setGuestEmail,
    guestEmailError,
    setGuestEmailError,
    guestEmailDirty,
    setGuestEmailDirty,
    guestPhone,
    setGuestPhone,
    guestPhoneError,
    setGuestPhoneError,
    guestPhoneDirty,
    setGuestPhoneDirty,
    aceptaDatos,
    setAceptaDatos,
    validatePhone,
    validateAddress,
    validateGuestEmail,
    costoEnvio,
    subtotalCart,
    totalFinal,
  }
}

type PaqueteConNegocio = { bodegaId: string; items: object[]; envioPropio?: { tarifa: number } | null }

/** Suma un envío por negocio: dentro de cada uno cobra solo el monto mayor de sus paquetes. */
export function envioPorNegocio(paquetes: PaqueteConNegocio[], metodos: Record<string, string>): number {
  const porNegocio = new Map<string, number>()
  paquetes.forEach((p, i) => {
    const empresaId = (p.items[0] as { empresaId?: unknown } | undefined)?.empresaId
    const base = empresaId != null ? `E${String(empresaId)}` : `B${p.bodegaId}-${i}`
    // Igual que el servidor: el envío propio lo cobra el negocio y nunca se mezcla con el de HotClick.
    const clave = metodos[p.bodegaId] === METODO_ENVIO_PROPIO ? `PROPIO-${base}` : base
    const monto = costoEnvioPaquete(p, metodos[p.bodegaId])
    porNegocio.set(clave, Math.max(porNegocio.get(clave) ?? 0, monto))
  })
  return [...porNegocio.values()].reduce((a, b) => a + b, 0)
}
