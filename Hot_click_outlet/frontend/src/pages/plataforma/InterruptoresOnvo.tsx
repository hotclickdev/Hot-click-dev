import { useEffect, useState } from 'react'
import { onvoCobroService, type InterruptoresOnvo as Valores } from '@/services/onvoCobroService'
import { Aviso, BOTON_PRIMARIO, Carga, Interruptor, TARJETA, TITULO } from './piezas'
import { ADVERTENCIA_SANDBOX, interruptoresDe } from './enlacePago'

/** Solo ADMIN: cobro por ONVO a nombre del negocio y enlaces de pago. Ambos apagados hasta validar con el sandbox. */
export default function InterruptoresOnvo() {
  const [valores, setValores] = useState<Valores>({ cobroANombreNegocio: false, enlacesPago: false })
  const [estado, setEstado] = useState<'carga' | 'listo' | 'error'>('carga')
  const [guardando, setGuardando] = useState(false)
  const [mensaje, setMensaje] = useState('')

  useEffect(() => {
    onvoCobroService.interruptores()
      .then(({ data }) => {
        const cuerpo = data as { data?: unknown }
        setValores(interruptoresDe(cuerpo?.data))
        setEstado('listo')
      })
      .catch((err: unknown) => { console.error(err); setEstado('error') })
  }, [])

  async function guardar() {
    setGuardando(true)
    setMensaje('')
    try {
      await onvoCobroService.guardarInterruptores(valores)
      setMensaje('Guardado.')
    } catch (err) {
      console.error(err)
      setMensaje('No se pudo guardar.')
    } finally {
      setGuardando(false)
    }
  }

  if (estado === 'carga') return <Carga />
  if (estado === 'error') return <Aviso>No se pudieron cargar los interruptores de ONVO.</Aviso>
  return (
    <section className={`${TARJETA} flex flex-col gap-3`} aria-label="Interruptores del cobro por ONVO">
      <h2 className={TITULO}>Cobro por ONVO</h2>
      <div className="grid">
        <Interruptor
          titulo="Cobrar a nombre del negocio (ONVO retiene la comisión)"
          detalle={ADVERTENCIA_SANDBOX}
          checked={valores.cobroANombreNegocio}
          onChange={(valor) => setValores((v) => ({ ...v, cobroANombreNegocio: valor }))}
        />
        <Interruptor
          titulo="Permitir crear enlaces de pago para facturas tardías"
          detalle={ADVERTENCIA_SANDBOX}
          checked={valores.enlacesPago}
          onChange={(valor) => setValores((v) => ({ ...v, enlacesPago: valor }))}
        />
      </div>
      {mensaje && <p role="status" className="rounded-[10px] bg-hc-blue-50 px-2.5 py-1.5 text-sm text-hc-blue-600">{mensaje}</p>}
      <div><button type="button" className={BOTON_PRIMARIO} disabled={guardando} onClick={() => void guardar()}>{guardando ? 'Guardando…' : 'Guardar'}</button></div>
    </section>
  )
}
