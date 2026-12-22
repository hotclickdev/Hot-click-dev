import useAuthStore from '@/store/authStore'
import { primerSegmento, puedeSegmento } from '@/utils/capacidades'
import { RUTA_EMPRENDEDOR } from '@/utils/planPaths'

/**
 * Segmento que decide la capacidad en el panel Emprendedor, donde la cuenta anida bajo `opciones/`:
 * `/emprendedor/opciones/cobro/nuevo` → `cobro`; `/emprendedor/pedidos/3` → `pedidos`; `/emprendedor/opciones` → `opciones`.
 */
export function segmentoEmprendedor(ruta: string): string {
  const resto = ruta.startsWith(RUTA_EMPRENDEDOR) ? ruta.slice(RUTA_EMPRENDEDOR.length) : ruta
  return primerSegmento(resto.replace(/^\/opciones\//, '/'))
}

/** Igual que en PyME / Plus: el Empleado no ve Tu plan, Mi dinero, Equipo… (el servidor le respondería 403). */
export function usePuedeRutaEmprendedor(): (ruta: string) => boolean {
  const capacidades = useAuthStore((s) => s.capacidades)
  return (ruta) => puedeSegmento(capacidades, segmentoEmprendedor(ruta))
}
