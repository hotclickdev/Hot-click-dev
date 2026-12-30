import { useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { posService } from '@/services/posService'
import { correoValido, falloRecibo } from './posPagoFormat'

type Estado = 'listo' | 'enviando' | 'enviado' | 'invalido' | 'yaEnviado' | 'error'

const MENSAJE: Partial<Record<Estado, string>> = {
  invalido: 'pos.pago.reciboCorreoInvalido',
  yaEnviado: 'pos.pago.reciboYaEnviado',
  error: 'pos.pago.reciboError',
}

/** Pide el correo del comprador y manda el recibo del cobro ya pagado. Solo se monta si el servidor lo tiene encendido. */
export default function PosPagoRecibo({ token }: Readonly<{ token: string }>) {
  const { t } = useTranslation()
  const [correo, setCorreo] = useState('')
  const [estado, setEstado] = useState<Estado>('listo')

  const enviar = async (e: FormEvent) => {
    e.preventDefault()
    if (estado === 'enviando') return
    if (!correoValido(correo)) {
      setEstado('invalido')
      return
    }
    setEstado('enviando')
    try {
      await posService.enviarReciboQr(token, correo.trim())
      setEstado('enviado')
    } catch (err: unknown) {
      setEstado(falloRecibo(err))
    }
  }

  if (estado === 'enviado') {
    return <p role="status" className="text-center text-[13px] leading-[18px] text-hc-n-900 print:hidden">{t('pos.pago.reciboEnviado')}</p>
  }

  const mensaje = MENSAJE[estado]
  return (
    <form onSubmit={(e) => void enviar(e)} noValidate className="flex flex-col gap-2 border-t border-hc-n-200 pt-3 print:hidden">
      <label htmlFor="pos-recibo-correo" className="text-[13px] font-semibold leading-[16px] text-hc-n-900">{t('pos.pago.reciboCorreo')}</label>
      <input
        id="pos-recibo-correo"
        type="email"
        inputMode="email"
        autoComplete="email"
        maxLength={150}
        value={correo}
        aria-invalid={estado === 'invalido'}
        aria-describedby="pos-recibo-uso"
        onChange={(e) => { setCorreo(e.target.value); if (estado !== 'enviando') setEstado('listo') }}
        className="min-h-[44px] w-full rounded-[12px] border border-hc-n-200 bg-hc-n-50 px-3 py-[10px] text-[14px] text-hc-n-900"
      />
      <p id="pos-recibo-uso" className="text-[12px] leading-[16px] text-hc-n-600">{t('pos.pago.reciboUso')}</p>
      {mensaje ? <p role="alert" className="text-[13px] leading-[18px] text-hc-red-600">{t(mensaje)}</p> : null}
      <button
        type="submit"
        disabled={estado === 'enviando'}
        className="min-h-[44px] w-full rounded-[12px] border border-hc-n-200 bg-hc-n-0 px-4 py-3 text-[14px] font-semibold text-hc-n-900 disabled:opacity-60"
      >
        {estado === 'enviando' ? t('pos.pago.reciboEnviando') : t('pos.pago.reciboEnviar')}
      </button>
    </form>
  )
}
