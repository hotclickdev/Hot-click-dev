import { useMemo, useSyncExternalStore } from 'react'
import { useTranslation } from 'react-i18next'
import { ChatBubbleLeftRightIcon } from '@heroicons/react/24/outline'
import { asesorActivo } from '@/config/featureFlags'
import type { ItemNav } from '@/prototipo/compartido/PrototipoSidebarNav'
import useAuthStore from '@/store/authStore'
import { puede } from '@/utils/capacidades'
import { esDuenoNegocio } from '@/utils/rolEquipo'
import useAsesorStore from './asesorStore'

/** Fase 0: interruptor encendido y solo el dueño del negocio. El permiso real lo decide el servidor. */
export function useAsesorVisible(): boolean {
  const rolEquipo = useAuthStore((s) => s.rolEquipo)
  const capacidades = useAuthStore((s) => s.capacidades)
  return asesorActivo() && esDuenoNegocio(rolEquipo) && puede(capacidades, 'ia')
}

export function useAsesorAbierto(): boolean {
  const abierto = useAsesorStore((s) => s.abierto)
  return useAsesorVisible() && abierto
}

/** Entrada «Asesor» del menú lateral: abre el cajón, no cambia de página. `null` si no corresponde mostrarla. */
export function useItemAsesor(): ItemNav | null {
  const { t } = useTranslation()
  const visible = useAsesorVisible()
  const abierto = useAsesorStore((s) => s.abierto)
  const abrir = useAsesorStore((s) => s.abrir)
  const etiqueta = t('asesor.nombre')
  return useMemo(
    () => (visible ? { to: '#asesor', etiqueta, Icono: ChatBubbleLeftRightIcon, accion: abrir, abierto } : null),
    [visible, etiqueta, abrir, abierto],
  )
}

/** Al abrir una pantalla desde el Asesor: en móvil la hoja la taparía, así que se cierra; en PC sigue abierta. */
export function useAlNavegar(): () => void {
  const cerrar = useAsesorStore((s) => s.cerrar)
  const esMovil = useEsMovil()
  return () => { if (esMovil) cerrar() }
}

const CONSULTA_MOVIL = '(max-width: 767.98px)'

function suscribirAncho(aviso: () => void) {
  const consulta = globalThis.matchMedia(CONSULTA_MOVIL)
  consulta.addEventListener('change', aviso)
  return () => consulta.removeEventListener('change', aviso)
}

/** Debajo de `md` el Asesor es una hoja que tapa la pantalla; de ahí en adelante, un cajón que convive con ella. */
export function useEsMovil(): boolean {
  return useSyncExternalStore(suscribirAncho, () => globalThis.matchMedia(CONSULTA_MOVIL).matches, () => false)
}
