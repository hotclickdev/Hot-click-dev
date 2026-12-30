/**
 * H-66: ¿el precio de venta quedó por debajo del de compra? Solo avisa (no bloquea):
 * sirve para atrapar errores de tipeo. Sin los dos precios cargados no hay aviso.
 */
export function vendeBajoCosto(compra: string, venta: string): boolean {
  const c = Number(compra)
  const v = Number(venta)
  if (!compra.trim() || !venta.trim() || !Number.isFinite(c) || !Number.isFinite(v)) return false
  return c > 0 && v > 0 && v < c
}
