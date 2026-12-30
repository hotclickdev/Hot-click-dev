import { create } from 'zustand'
import { persist } from 'zustand/middleware'
import type { EmpresaTiendaPublica } from '@/types/tienda'
import type { ItemCarritoTienda } from '@/types/carrito'
import type { Producto } from '@/types/producto'
import type { Id } from '@/types/api'
import type { LineaPedido } from '@/types/pedido'
import { precioUnitarioEfectivo } from '@/utils/precioProducto'
import { topeStock } from '@/utils/stock'

type TiendaState = {
  slug: string | null
  empresa: EmpresaTiendaPublica | null
  setEmpresa: (slug: string, data: EmpresaTiendaPublica) => void
  clearEmpresa: () => void
  carrito: ItemCarritoTienda[]
  agregarAlCarrito: (producto: Producto, cantidad?: number) => void
  quitarDelCarrito: (productoId: Id) => void
  actualizarCantidad: (productoId: Id, cantidad: number) => void
  vaciarCarrito: () => void
  totalItems: () => number
  totalImporte: () => number
  itemsParaPedido: () => LineaPedido[]
}

/**
 * Estado global de la tienda pública (/tienda/{slug}).
 *
 * - `empresa`: metadatos del emprendedor (nombre, colores, logo, etc.)
 * - `carrito`: ítems aislados de esta tienda (separados del cartStore de HOTCLICK)
 *
 * El carrito se persiste en localStorage bajo la key `tienda-carrito` pero
 * se resetea automáticamente cuando el slug cambia, garantizando aislamiento.
 */

/** Encargo por personalizar: se pide sin tope de stock (conserva lo que hoy se permite). */
const esEncargo = (producto: Producto) => producto.esPersonalizado === true

/** Datos que se refrescan al volver a agregar un producto que ya estaba: precio, oferta, encargo, stock y foto. */
const datosFrescos = (producto: Producto): Partial<Producto> => ({
  precio: producto.precio,
  precioVenta: producto.precioVenta,
  enOferta: producto.enOferta,
  precioOferta: producto.precioOferta,
  precioEfectivo: producto.precioEfectivo,
  esPersonalizado: producto.esPersonalizado,
  stock: producto.stock,
  imagenUrl: producto.imagenUrl,
  imagenPrincipalUrl: producto.imagenPrincipalUrl,
})

/** Rehidratación: descarta líneas sin producto y ajusta las cantidades que pasan del stock guardado. */
const carritoRecuperado = (carrito: unknown): ItemCarritoTienda[] => {
  if (!Array.isArray(carrito)) return []
  return (carrito as ItemCarritoTienda[])
    .filter(i => Boolean(i) && Boolean(i.producto))
    .map(i => esEncargo(i.producto) ? i : { ...i, cantidad: Math.min(i.cantidad, topeStock(i.producto.stock)) })
    .filter(i => i.cantidad > 0)
}

const useTiendaStore = create<TiendaState>()(
  persist(
    (set, get) => ({
      // ── Empresa activa ───────────────────────────────────────────────────────
      slug:    null,
      empresa: null,   // { slug, nombreComercial, logoUrl, colorPrimario, colorSecundario, colorAcento, tagline, whatsapp, moneda }

      setEmpresa: (slug, data) => {
        // Si el slug cambió, limpia el carrito del slug anterior
        if (get().slug && get().slug !== slug) {
          set({ slug, empresa: data, carrito: [] })
        } else {
          set({ slug, empresa: data })
        }
      },

      clearEmpresa: () => set({ slug: null, empresa: null, carrito: [] }),

      // ── Carrito de la tienda ─────────────────────────────────────────────────
      carrito: [],  // [{ producto, cantidad }]

      agregarAlCarrito: (producto, cantidad = 1) => {
        if (cantidad <= 0) return
        const carrito = get().carrito
        const existente = carrito.find(i => i.producto.id === producto.id)
        if (existente) {
          const tope = esEncargo(producto) ? Infinity : topeStock(producto.stock)
          if (tope <= 0) return
          set({
            carrito: carrito.map(i =>
              i.producto.id === producto.id
                ? { producto: { ...i.producto, ...datosFrescos(producto) }, cantidad: Math.min(i.cantidad + cantidad, tope) }
                : i
            ),
          })
          return
        }
        if (!esEncargo(producto) && topeStock(producto.stock) <= 0) return
        set({
          carrito: [...carrito, {
            producto,
            cantidad: esEncargo(producto) ? cantidad : Math.min(cantidad, topeStock(producto.stock)),
          }],
        })
      },

      quitarDelCarrito: (productoId) =>
        set({ carrito: get().carrito.filter(i => i.producto.id !== productoId) }),

      actualizarCantidad: (productoId, cantidad) => {
        if (cantidad <= 0) {
          get().quitarDelCarrito(productoId)
          return
        }
        const linea = get().carrito.find(i => i.producto.id === productoId)
        if (!linea) return
        const nueva = esEncargo(linea.producto) ? cantidad : Math.min(cantidad, topeStock(linea.producto.stock))
        if (nueva <= 0) {
          get().quitarDelCarrito(productoId)
          return
        }
        set({
          carrito: get().carrito.map(i =>
            i.producto.id === productoId ? { ...i, cantidad: nueva } : i
          ),
        })
      },

      vaciarCarrito: () => set({ carrito: [] }),

      // ── Getters derivados ────────────────────────────────────────────────────
      totalItems:   () => get().carrito.reduce((s, i) => s + i.cantidad, 0),
      totalImporte: () => get().carrito.reduce((s, i) => s + precioUnitarioEfectivo(i.producto) * i.cantidad, 0),

      itemsParaPedido: () =>
        get().carrito.map(i => ({ productoId: i.producto.id as Id, cantidad: i.cantidad })),
    }),
    {
      name: 'tienda-carrito',
      partialize: (state) => ({
        slug:    state.slug,
        empresa: state.empresa,
        carrito: state.carrito,
      }),
      merge: (persisted, current) => ({
        ...current,
        ...(persisted as object),
        carrito: carritoRecuperado((persisted as Partial<TiendaState>)?.carrito),
      }),
    }
  )
)

export default useTiendaStore
