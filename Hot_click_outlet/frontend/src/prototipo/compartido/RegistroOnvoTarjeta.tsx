import { useEffect, useState } from 'react'
import { useToast } from '@/components/ui/Toast'
import { metodosCobroService, type CuentaOnvoApi } from '@/services/metodosCobroService'
import { Boton } from './ui'
import { enlaceOnvoSeguro, vistaRegistroOnvo } from './registroOnvo'

const TONO: Record<'info' | 'exito' | 'aviso', string> = {
  info: 'bg-[var(--hc-info-bg)] text-[var(--hc-info)]',
  exito: 'bg-[var(--hc-success-bg)] text-hc-success',
  aviso: 'bg-[var(--hc-warning-bg)] text-hc-warning',
}

/**
 * Registro del negocio en ONVO: el dueño toca el botón y completa sus datos en la página de ONVO.
 * El estado se actualiza solo (la plataforma consulta a ONVO); acá solo se lee.
 */
export default function RegistroOnvoTarjeta() {
  const toast = useToast()
  const [cuenta, setCuenta] = useState<CuentaOnvoApi | null>(null)
  const [abriendo, setAbriendo] = useState(false)

  useEffect(() => {
    let vivo = true
    const leer = () => {
      void metodosCobroService
        .onvoEstado()
        .then(({ data }) => { if (vivo) setCuenta(data) })
        .catch(() => { /* sin estado no se muestra la tarjeta */ })
    }
    leer()
    // ONVO no regresa solo a HotClick: al volver a esta pestaña se vuelve a leer el estado.
    const alVolver = () => { if (document.visibilityState === 'visible') leer() }
    document.addEventListener('visibilitychange', alVolver)
    window.addEventListener('focus', leer)
    return () => {
      vivo = false
      document.removeEventListener('visibilitychange', alVolver)
      window.removeEventListener('focus', leer)
    }
  }, [])

  if (!cuenta) return null
  const vista = vistaRegistroOnvo(cuenta.estado)

  async function completar() {
    setAbriendo(true)
    try {
      const { data } = await metodosCobroService.onvoEnlace()
      const url = enlaceOnvoSeguro(data.enlace)
      if (!url) {
        toast({ message: 'ONVO todavía no entregó el enlace. Probá de nuevo en un minuto.', type: 'info' })
        return
      }
      window.location.assign(url)
    } catch {
      toast({ message: 'No se pudo abrir el registro en ONVO. Probá de nuevo.', type: 'error' })
    } finally {
      setAbriendo(false)
    }
  }

  return (
    <section
      aria-label="Registro en ONVO"
      className={`flex flex-col gap-2 rounded-xl px-4 py-3 ${TONO[vista.tono]}`}
    >
      <p className="text-sm font-semibold">{vista.titulo}</p>
      <p className="text-[13px] leading-5">{vista.detalle}</p>
      {vista.accion ? (
        cuenta.puedeCompletar ? (
          <Boton disabled={abriendo} onClick={() => void completar()}>
            {abriendo ? 'Abriendo ONVO…' : 'Completar registro en ONVO'}
          </Boton>
        ) : (
          <p className="text-[12px]">Solo el propietario del negocio puede completar este registro.</p>
        )
      ) : null}
    </section>
  )
}
