import { useState, useEffect, useRef } from 'react'
import { useNavigate } from 'react-router-dom'
import type { TFunction } from 'i18next'
import { productService, normalizeProduct } from '@/services/productService'
import useCartStore from '@/store/cartStore'
import { avisarSiTopeCarrito } from '@/store/avisarTopeCarrito'
import useRecentlyViewedStore from '@/store/recentlyViewedStore'
import { useToast } from '@/components/ui/Toast'
import { analytics } from '@/utils/analytics'
import { bumpGustosDesdeVista } from '@/utils/gustos'
import type { Producto } from '@/types/producto'
import type { Id } from '@/types/api'
import {
  parseTallas,
  listaProductosDesdePagina,
  variantesDesdeRespuesta,
  listaImagenesProducto,
  nombreError,
  estaAgotado,
  tiendaDesdeCatalogo,
} from './productoHelpers'
import type { VarianteProducto } from './productoHelpers'
import type { PersonalizacionCarrito } from '@/types/carrito'
import { encargoService, encargoDesdeRespuesta } from '@/services/encargoService'
import useAuthStore from '@/store/authStore'
import { useTurnstileForm } from '@/hooks/useTurnstileForm'
import { mensajeErrorApi } from '@/utils/mensajeErrorApi'
import { esAgregadoRepetido } from './antirreboteAgregar'
import { decidirComprarAhora } from './comprarAhora'

/** Debajo del breakpoint `lg` de Tailwind: la ficha móvil de Figma (390 px). */
const MEDIA_MOVIL = '(max-width: 1023.98px)'

export function useProductDetail(id: string | undefined, t: TFunction) {
  const navigate = useNavigate()
  const addItem = useCartStore((s) => s.addItem)
  const toast = useToast()

  const [product, setProduct] = useState<Producto | null>(null)
  const [loading, setLoading] = useState(true)
  const [quantity, setQuantity] = useState(1)
  const [activeTab, setActiveTab] = useState<string | null>(null)
  const [justAdded, setJustAdded] = useState(false)
  const [hojaAgregadoAbierta, setHojaAgregadoAbierta] = useState(false)
  const [recommendations, setRecommendations] = useState<Producto[]>([])
  const [galeria, setGaleria] = useState<string[]>([])
  const [activeImg, setActiveImg] = useState(0)
  const [variantes, setVariantes] = useState<VarianteProducto[]>([])
  const [tallaSeleccionada, setTallaSeleccionada] = useState<string | null>(null)
  const [tallaElegida, setTallaElegida] = useState(false)
  const [personalizacion, setPersonalizacion] = useState<PersonalizacionCarrito>({ imagenes: [], notas: '' })
  const [contactoEncargo, setContactoEncargo] = useState({ nombre: '', email: '', telefono: '' })
  const [enviandoEncargo, setEnviandoEncargo] = useState(false)
  const {
    turnstileRef, turnstileToken, setTurnstileToken,
    resetTurnstile, turnstileSiteKey, turnstileBloqueaSubmit,
  } = useTurnstileForm()
  const addTimeout = useRef<ReturnType<typeof setTimeout> | null>(null)
  const ultimoAgregado = useRef(0)
  const mainCTARef = useRef<HTMLButtonElement>(null)
  const addRecentlyViewed = useRecentlyViewedStore((s) => s.addItem)
  const recentlyViewed = useRecentlyViewedStore((s) => s.items)

  useEffect(() => {
    const controller = new AbortController()
    /* eslint-disable react-hooks/set-state-in-effect -- reset de ficha al cambiar id */
    setLoading(true)
    setRecommendations([])
    setGaleria([])
    setActiveImg(0)
    /* eslint-enable react-hooks/set-state-in-effect */
    productService.getById(id as Id)
      .then(({ data }) => {
        const p = normalizeProduct(data)
        if (!p) {
          setProduct(null)
          return
        }
        setProduct(p)
        // La foto principal ya viene en la ficha: se pinta sin esperar la petición de la galería (LCP, N-014).
        setGaleria(p.imagenUrl ? [p.imagenUrl] : [])
        setTallaSeleccionada(parseTallas(p.talla)[0] ?? null)
        setTallaElegida(false)
        addRecentlyViewed(p)
        bumpGustosDesdeVista(p)
        analytics.productView(p)
        if (p.especificaciones?.trim()) setActiveTab('especificaciones')
        else if (p.comoUsar?.trim()) setActiveTab('como-usar')
      })
      .catch((err: unknown) => {
        if (nombreError(err) === 'CanceledError') return
        setProduct(null)
      })
      .finally(() => { if (!controller.signal.aborted) setLoading(false) })
    return () => controller.abort()
    // eslint-disable-next-line react-hooks/exhaustive-deps -- recarga solo al cambiar el id de ruta
  }, [id])

  // La ficha no trae la tienda: se completa con el listado público (fila de tienda, Figma `28:839`).
  const faltaTienda = Boolean(product && !product.empresaNombre && product.empresaId)
  useEffect(() => {
    if (!faltaTienda || !product) return
    const empresaId = product.empresaId
    let vigente = true
    productService.getAll(0, 100)
      .then(({ data }) => {
        const tienda = tiendaDesdeCatalogo(listaProductosDesdePagina(data), empresaId)
        if (vigente && tienda) setProduct((prev) => (prev && String(prev.empresaId) === String(empresaId) ? { ...prev, ...tienda } : prev))
      })
      .catch(() => {})
    return () => { vigente = false }
    // eslint-disable-next-line react-hooks/exhaustive-deps -- solo al cargar una ficha sin tienda
  }, [faltaTienda, product?.id])

  useEffect(() => {
    if (!product?.id) return
    productService.getImagenes(product.id)
      .then((r) => {
        const imgs = listaImagenesProducto(r.data)
        const urls = imgs
          .sort((a, b) => Number(a.posicion ?? 0) - Number(b.posicion ?? 0))
          .map((i) => i.urlImagen)
          .filter((u): u is string => Boolean(u) && typeof u === 'string')
        if (urls.length > 0) {
          const main = product.imagenUrl
          const todas = main ? [main, ...urls.filter((u) => u !== main)] : urls
          setGaleria(todas)
        } else {
          setGaleria(product.imagenUrl ? [product.imagenUrl] : [])
        }
      })
      .catch(() => { setGaleria(product.imagenUrl ? [product.imagenUrl] : []) })
    // eslint-disable-next-line react-hooks/exhaustive-deps -- galería sigue al id; imagenUrl es del mismo producto
  }, [product?.id])

  useEffect(() => {
    if (!product) return
    const controller = new AbortController()
    productService.getRecommendations(product.id as Id, { signal: controller.signal })
      .then((recs) => setRecommendations(recs))
      .catch((err: unknown) => { console.error(err) })
    return () => controller.abort()
    // eslint-disable-next-line react-hooks/exhaustive-deps -- recomendaciones por id de producto
  }, [product?.id])

  useEffect(() => {
    if (!product?.grupoVarianteId) {
      // eslint-disable-next-line react-hooks/set-state-in-effect -- sin grupo no hay swatches
      setVariantes([])
      return
    }
    const controller = new AbortController()
    productService.getVariantes(product.id as Id, { signal: controller.signal })
      .then((vs) => setVariantes(variantesDesdeRespuesta(vs).filter((v) => v.id !== product.id)))
      .catch((err: unknown) => { console.error(err) })
    return () => controller.abort()
  }, [product?.grupoVarianteId, product?.id])

  useEffect(() => () => clearTimeout(addTimeout.current ?? undefined), [])

  const inStock = product ? !estaAgotado(product) : false
  const atMax = product ? quantity >= product.stock : false

  const handleDecrease = () => setQuantity((q) => Math.max(1, q - 1))

  const handleIncrease = () => {
    if (atMax) {
      toast({
        message: t('product.lowStock', { count: product!.stock }),
        type: 'warning',
      })
      return
    }
    setQuantity((q) => q + 1)
  }

  const handleAdd = () => {
    if (justAdded) return
    if (product?.esPersonalizado && product.modoPrecioPersonalizado !== 'FIJO') {
      void handleSolicitarEncargo()
      return
    }
    if (!inStock) return
    if (product?.esPersonalizado && !tieneReferencia(personalizacion)) {
      toast({ message: 'Subí al menos una imagen o escribí notas para el artista', type: 'warning' })
      return
    }
    agregarAlPedido({ conAviso: true })
  }

  /** Cambio de talla hecho por la persona (la de fábrica no cuenta como elegida para «Comprar ahora»). */
  const seleccionarTalla = (talla: string) => {
    setTallaElegida(true)
    setTallaSeleccionada(talla)
  }

  /**
   * «Comprar ahora» (VITE_FF_COMPRA_RAPIDA): agrega este producto al pedido (conserva lo que ya hubiera) y va directo al
   * pago, sin la hoja «Agregado» ni la pantalla del carrito. Topes de carrito y stock los aplica `addItem`.
   */
  const handleComprarAhora = () => {
    if (!product || justAdded) return
    const decision = decidirComprarAhora(product, tallaElegida)
    if (decision === 'elegir-talla') {
      toast({ message: t('product.elegirTalla'), type: 'warning' })
      return
    }
    if (decision !== 'comprar') return
    const previos = useCartStore.getState().items.length
    if (!agregarAlPedido({ conAviso: false })) return
    if (previos > 0) toast({ message: t('product.pedidoPrevio', { cantidad: previos }), type: 'info' })
    navigate('/checkout')
  }

  async function handleSolicitarEncargo() {
    if (!product || enviandoEncargo) return
    if (!tieneReferencia(personalizacion)) {
      toast({ message: 'Subí al menos una imagen o escribí notas para el artista', type: 'warning' })
      return
    }
    const userName = useAuthStore.getState().userName
    const userEmail = useAuthStore.getState().userEmail
    const nombre = contactoEncargo.nombre.trim() || userName || ''
    const email = contactoEncargo.email.trim() || userEmail || ''
    if (!nombre || !email) {
      toast({ message: 'Indicá tu nombre y email para enviar el encargo', type: 'warning' })
      return
    }
    if (personalizacion.presupuestoTipo === 'RANGO') {
      const min = Number(personalizacion.presupuestoMin)
      const max = Number(personalizacion.presupuestoMax)
      if (!min || !max || max < min) {
        toast({ message: 'Indicá un rango de presupuesto válido o elegí sin presupuesto', type: 'warning' })
        return
      }
    }
    setEnviandoEncargo(true)
    try {
      const presupuestoTipo = personalizacion.presupuestoTipo ?? 'SIN_PRESUPUESTO'
      const { data } = await encargoService.crear({
        productoId: product.id as Id,
        nombreCliente: nombre,
        email,
        telefono: contactoEncargo.telefono.trim() || undefined,
        notas: personalizacion.notas,
        tallaSeleccionada: tallaSeleccionada || undefined,
        imagenes: personalizacion.imagenes || [],
        presupuestoTipo,
        presupuestoMin: presupuestoTipo === 'RANGO' ? Number(personalizacion.presupuestoMin) : undefined,
        presupuestoMax: presupuestoTipo === 'RANGO' ? Number(personalizacion.presupuestoMax) : undefined,
        turnstileToken: turnstileToken || undefined,
      })
      const encargo = encargoDesdeRespuesta(data)
      toast({ message: 'Encargo enviado. Te avisaremos cuando el artista responda.', type: 'success' })
      if (encargo?.tokenPublico) navigate(`/encargo/${encargo.tokenPublico}`)
    } catch (err: unknown) {
      toast({ message: mensajeErrorApi(err, 'No se pudo enviar el encargo'), type: 'error' })
      resetTurnstile()
    } finally {
      setEnviandoEncargo(false)
    }
  }

  /** Devuelve `true` si el producto quedó en el pedido (no hubo rebote de doble toque ni tope de carrito). */
  function agregarAlPedido({ conAviso }: { conAviso: boolean }): boolean {
    const ahora = Date.now()
    if (esAgregadoRepetido(ultimoAgregado.current, ahora)) return false
    ultimoAgregado.current = ahora
    const productoActual = product as Producto
    const pers = productoActual.esPersonalizado
      ? {
          ...personalizacion,
          tallaSeleccionada: tallaSeleccionada || personalizacion.tallaSeleccionada,
        }
      : undefined
    const agregado = addItem({
      ...normalizeProduct(productoActual),
      tallaSeleccionada,
      personalizacion: pers,
    } as Producto, quantity)
    if (!avisarSiTopeCarrito(agregado, (m) => toast({ message: m, type: 'error' }))) return false
    if (!conAviso) return true
    // Figma 45:1607: en móvil la ficha no tiene header ni barra inferior, así que la hoja es el camino al carrito.
    if (globalThis.matchMedia?.(MEDIA_MOVIL).matches) {
      setHojaAgregadoAbierta(true)
      return true
    }
    const qtyPrefix = quantity > 1 ? `${quantity}× ` : ''
    toast({
      message: t('product.added', { name: `${qtyPrefix}${productoActual.nombre}` }),
      type: 'success',
      // QA 30-nov, M10: el mismo acceso a «Ver pedido» que la hoja de móvil.
      accion: { label: t('comprador.hoja.verPedido'), onClick: () => navigate('/carrito') },
      seCierraSolo: true,
    })
    setJustAdded(true)
    addTimeout.current = setTimeout(() => setJustAdded(false), 1400)
    return true
  }

  return {
    product, loading, quantity, activeTab, setActiveTab, justAdded, hojaAgregadoAbierta, setHojaAgregadoAbierta,
    recommendations, galeria, activeImg, setActiveImg,
    variantes, tallaSeleccionada, setTallaSeleccionada, seleccionarTalla, handleComprarAhora, mainCTARef,
    recentlyViewed, inStock, atMax, handleDecrease, handleIncrease, handleAdd,
    personalizacion, setPersonalizacion, contactoEncargo, setContactoEncargo, enviandoEncargo,
    turnstileRef, setTurnstileToken, turnstileSiteKey, turnstileBloqueaSubmit,
  }
}

function tieneReferencia(p: PersonalizacionCarrito) {
  const imgs = (p.imagenes || []).some(Boolean)
  const notas = Boolean(p.notas?.trim())
  return imgs || notas
}
