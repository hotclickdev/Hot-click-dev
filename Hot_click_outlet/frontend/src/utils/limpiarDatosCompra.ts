import useCartStore from '@/store/cartStore'
import useTiendaStore from '@/store/tiendaStore'

/**
 * Al cerrar sesión (o al caducar) en un dispositivo compartido nada de lo que dejó la persona anterior debe
 * quedar a la vista de la siguiente: carrito del marketplace, carrito de la tienda aislada y restos de checkout.
 * NO se llama al recargar como invitado ni al iniciar sesión (ahí el carrito de invitado se conserva/fusiona).
 */
const CLAVES_LOCAL = ['hotclick-cart', 'tienda-carrito', 'hc-cart-email', 'hc-session-id', 'hc-abandoned-sent-ts']
/** Historiales del asesor de IA (mensajes y id de sesión por tienda): datos de la persona anterior. */
const PREFIJOS_ASESOR = ['hc-chat-msgs-', 'hotclick_chat_']
const CLAVES_SESION = ['hc-ultimo-pedido', 'hc-guest-checkout', 'hc-intento-compra']

export function limpiarDatosCompra(): void {
  try {
    useCartStore.getState().clearCart()
    useTiendaStore.getState().vaciarCarrito()
  } catch { /* el store aún no está listo: se borran las claves igualmente */ }
  try {
    CLAVES_LOCAL.forEach((k) => localStorage.removeItem(k))
    CLAVES_SESION.forEach((k) => sessionStorage.removeItem(k))
    for (let i = sessionStorage.length - 1; i >= 0; i--) {
      const k = sessionStorage.key(i)
      if (k && (k.startsWith('hc-cancel-token:') || PREFIJOS_ASESOR.some((p) => k.startsWith(p)))) sessionStorage.removeItem(k)
    }
    for (let i = localStorage.length - 1; i >= 0; i--) {
      const k = localStorage.key(i)
      if (k && PREFIJOS_ASESOR.some((p) => k.startsWith(p))) localStorage.removeItem(k)
    }
  } catch { /* sin almacenamiento disponible */ }
}
