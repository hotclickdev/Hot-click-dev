import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { facturaDelComprador, facturaPedidoService, type FacturaPedidoComprador } from '@/services/facturaPedidoService'
import { soloDigitos, validarSolicitud, type ErroresSolicitud } from '@/utils/facturaPedido'
import type { PedidoCliente } from '../pedidoHelpers'

const CAMPO = 'min-h-[40px] w-full rounded-[10px] border border-hc-n-200 bg-hc-n-0 px-[10px] text-[13px] text-hc-n-900'
const BOTON = 'flex w-full items-center justify-center rounded-[10px] border border-hc-n-200 bg-hc-n-0 px-[10px] py-[9px] text-[12px] font-semibold text-hc-blue-600'

function fechaCorta(iso: string | null): string {
  if (!iso) return ''
  const d = new Date(iso)
  return Number.isNaN(d.getTime()) ? '' : new Intl.DateTimeFormat(undefined, { day: 'numeric', month: 'long' }).format(d)
}

/**
 * «Pedir factura electrónica» de un paquete entregado. Solo aparece si el servidor dice que la función está
 * disponible y la ventana de 2 días sigue abierta (o si ya se pidió). Cédula, nombre y correo son lo mínimo.
 */
export default function PedirFacturaPaquete({ paquete }: { paquete: PedidoCliente }) {
  const { t } = useTranslation()
  const [estado, setEstado] = useState<FacturaPedidoComprador | null>(null)
  const [abierto, setAbierto] = useState(false)
  const [enviando, setEnviando] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [errores, setErrores] = useState<ErroresSolicitud>({})
  const [valores, setValores] = useState({ cedula: '', nombre: '', correo: '' })

  useEffect(() => {
    if (paquete.id == null) return
    let vivo = true
    facturaPedidoService.estadoComprador(paquete.id)
      .then((r) => { if (vivo) setEstado(facturaDelComprador(r)) })
      .catch(() => { if (vivo) setEstado(null) })
    return () => { vivo = false }
  }, [paquete.id])

  if (paquete.id == null || !estado?.disponible) return null
  if (estado.estado) {
    return <p role="status" className="text-[12px] leading-[16px] text-hc-n-600">{t('misPedidos.factura.solicitada')}</p>
  }
  if (!estado.puedePedir) {
    return estado.motivo === 'VENTANA_CERRADA'
      ? <p className="text-[12px] leading-[16px] text-hc-n-600">{t('misPedidos.factura.ventanaCerrada')}</p>
      : null
  }

  const enviar = async (e: React.FormEvent) => {
    e.preventDefault()
    const v = { cedula: soloDigitos(valores.cedula), nombre: valores.nombre.trim(), correo: valores.correo.trim() }
    const errs = validarSolicitud(v)
    setErrores(errs)
    if (Object.keys(errs).length > 0) return
    setEnviando(true)
    setError(null)
    try {
      await facturaPedidoService.pedirFactura(paquete.id as number, v)
      setEstado({ ...estado, puedePedir: false, estado: 'SOLICITADA' })
    } catch (err) {
      const msg = (err as { response?: { data?: { message?: string } } })?.response?.data?.message
      setError(msg ?? t('common.error'))
    } finally {
      setEnviando(false)
    }
  }

  if (!abierto) {
    return (
      <button type="button" className={BOTON} onClick={() => setAbierto(true)}>
        {t('misPedidos.factura.pedir')}
        {estado.hasta ? ` · ${t('misPedidos.factura.hasta', { fecha: fechaCorta(estado.hasta) })}` : ''}
      </button>
    )
  }
  return (
    <form onSubmit={enviar} className="flex flex-col gap-[8px]" aria-label={t('misPedidos.factura.pedir')} noValidate>
      <p className="text-[12px] leading-[16px] text-hc-n-600">{t('misPedidos.factura.aviso')}</p>
      <label className="flex flex-col gap-[4px] text-[12px] text-hc-n-600">
        {t('misPedidos.factura.cedula')}
        <input className={CAMPO} inputMode="numeric" autoComplete="off" value={valores.cedula} aria-invalid={errores.cedula === true}
          onChange={(e) => setValores({ ...valores, cedula: e.target.value })} />
        {errores.cedula && <span role="alert" className="text-hc-red-600">{t('misPedidos.factura.errorCedula')}</span>}
      </label>
      <label className="flex flex-col gap-[4px] text-[12px] text-hc-n-600">
        {t('misPedidos.factura.nombre')}
        <input className={CAMPO} autoComplete="name" value={valores.nombre} aria-invalid={errores.nombre === true}
          onChange={(e) => setValores({ ...valores, nombre: e.target.value })} />
        {errores.nombre && <span role="alert" className="text-hc-red-600">{t('misPedidos.factura.errorNombre')}</span>}
      </label>
      <label className="flex flex-col gap-[4px] text-[12px] text-hc-n-600">
        {t('misPedidos.factura.correo')}
        <input className={CAMPO} type="email" autoComplete="email" value={valores.correo} aria-invalid={errores.correo === true}
          onChange={(e) => setValores({ ...valores, correo: e.target.value })} />
        {errores.correo && <span role="alert" className="text-hc-red-600">{t('misPedidos.factura.errorCorreo')}</span>}
      </label>
      {error && <p role="alert" className="text-[12px] text-hc-red-600">{error}</p>}
      <button type="submit" disabled={enviando} className={BOTON}>{enviando ? t('common.loading') : t('misPedidos.factura.enviar')}</button>
    </form>
  )
}
