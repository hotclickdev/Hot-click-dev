import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { visibilidadInventarioService, type DatosVisibles } from '@/services/visibilidadInventarioService'
import { useToast } from '@/components/ui/Toast'
import { mensajeErrorEquipo } from '@/pages/admin/equipo/equipoHelpers'

const DATOS = ['bodega', 'existencias', 'costos'] as const

/**
 * Qué ve el equipo de inventario (PyME y Negocio Plus). El servidor decide si se puede configurar; en otros planes
 * no se pinta nada.
 */
export default function VisibilidadInventarioEquipo() {
  const { t } = useTranslation()
  const toast = useToast()
  const [empleado, setEmpleado] = useState<DatosVisibles | null>(null)
  const [guardando, setGuardando] = useState(false)

  useEffect(() => {
    let vivo = true
    visibilidadInventarioService.ver()
      .then((v) => {
        if (vivo && v?.puedeConfigurar && v.empleado) setEmpleado(v.empleado)
      })
      .catch(() => {
        // Sin respuesta no se muestra la sección: la configuración guardada sigue igual en el servidor.
      })
    return () => { vivo = false }
  }, [])

  if (!empleado) return null

  async function cambiar(siguiente: DatosVisibles) {
    const anterior = empleado
    setEmpleado(siguiente)
    setGuardando(true)
    try {
      await visibilidadInventarioService.guardar(siguiente)
      toast({ message: t('equipoPanel.inventario.guardado'), type: 'success' })
    } catch (err: unknown) {
      setEmpleado(anterior)
      toast({ message: mensajeErrorEquipo(err, t('equipoPanel.inventario.error')), type: 'error' })
    } finally {
      setGuardando(false)
    }
  }

  return <OpcionesVisibilidad empleado={empleado} guardando={guardando} onCambio={(v) => void cambiar(v)} />
}

type OpcionesProps = Readonly<{
  empleado: DatosVisibles
  guardando: boolean
  onCambio: (siguiente: DatosVisibles) => void
}>

/** Las tres casillas; marcada = el equipo lo ve. */
export function OpcionesVisibilidad({ empleado, guardando, onCambio }: OpcionesProps) {
  const { t } = useTranslation()
  return (
    <fieldset className="mt-6 rounded-[10px] border border-hc-border bg-hc-surface p-4 md:max-w-[760px]" disabled={guardando}>
      <legend className="px-1 text-sm font-semibold">{t('equipoPanel.inventario.titulo')}</legend>
      <p className="text-xs text-hc-muted">{t('equipoPanel.inventario.ayuda')}</p>
      {DATOS.map((dato) => (
        <label key={dato} className="flex min-h-11 items-center gap-3 text-sm">
          <input
            type="checkbox"
            className="size-5"
            checked={empleado[dato]}
            onChange={(e) => onCambio({ ...empleado, [dato]: e.target.checked })}
          />
          {t(`equipoPanel.inventario.${dato}`)}
        </label>
      ))}
    </fieldset>
  )
}
