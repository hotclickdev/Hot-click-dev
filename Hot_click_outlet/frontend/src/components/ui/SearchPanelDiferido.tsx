import { useEffect } from 'react'
import { useLocation } from 'react-router-dom'
import { useHuboInteraccion, useModuloDiferido } from '@/hooks/useModuloDiferido'
import { useAvisoCargaFallida } from '@/hooks/useAvisoCargaFallida'
import useUiStore from '@/store/uiStore'

const importarPanel = () => import('./SearchPanel')
const cerrarBusqueda = () => useUiStore.getState().setSearchOpen(false)

/** Monta la búsqueda activa cuando hace falta: baja tras la primera interacción o al abrirla, no en el JS inicial. */
export default function SearchPanelDiferido() {
  const { pathname } = useLocation()
  const abierto = useUiStore((s) => s.searchOpen)
  const { modulo, fallo } = useModuloDiferido(importarPanel, useHuboInteraccion() || abierto)

  // Cambiar de página cierra la búsqueda. Vive acá y no en el panel: si se montara ya abierto, este efecto lo cerraría.
  useEffect(() => cerrarBusqueda(), [pathname])
  useAvisoCargaFallida(fallo && abierto, cerrarBusqueda)

  const Panel = modulo?.default
  return Panel ? <Panel /> : null
}
