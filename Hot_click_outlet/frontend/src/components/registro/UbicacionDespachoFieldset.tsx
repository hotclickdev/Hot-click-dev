import CamposUbicacion from '@/prototipo/compartido/CamposUbicacion'
import type { UbicacionDespachoForm } from '@/hooks/useUbicacionDespachoForm'

type Props = Readonly<{
  form: UbicacionDespachoForm
  opcional?: boolean
}>

/** Ubicación de despacho dentro del alta de un negocio: crea su primera bodega. */
export default function UbicacionDespachoFieldset({ form, opcional = false }: Props) {
  return (
    <fieldset className="min-w-0 border-0 p-0 m-0">
      <legend className="text-sm font-semibold" style={{ color: 'var(--hc-text)' }}>
        {opcional ? 'Ubicación de despacho (opcional)' : 'Ubicación de despacho *'}
      </legend>
      <p className="text-xs mt-1 mb-3" style={{ color: 'var(--hc-muted)', lineHeight: 1.5 }}>
        {opcional
          ? 'Podés cargarla ahora o después desde tu panel. Si empezás a llenarla, completá provincia, cantón y dirección.'
          : 'Desde acá salen tus pedidos. La necesitamos para aprobar el negocio.'}
      </p>
      <CamposUbicacion ubicacion={form.ubicacion} onChange={form.setUbicacion} errores={form.errores} />
    </fieldset>
  )
}
