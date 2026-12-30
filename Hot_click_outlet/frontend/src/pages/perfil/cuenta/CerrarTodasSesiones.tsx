import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { ConfirmModal } from '@/components/ui/ConfirmModal'
import { IcoSalir } from './iconosCuenta'

type Props = {
  /** Llama al servidor y, si sale bien, cierra la sesión local y va a /login. Lanza si falla. */
  onConfirmar: () => Promise<void>
  onError: () => void
}

/** «Cerrar sesión en todos los dispositivos» con el diálogo de confirmación propio de la app (nunca el nativo del navegador). */
export default function CerrarTodasSesiones({ onConfirmar, onError }: Readonly<Props>) {
  const { t } = useTranslation()
  const [abierto, setAbierto] = useState(false)
  const [enviando, setEnviando] = useState(false)

  const confirmar = async () => {
    setEnviando(true)
    try {
      await onConfirmar()
    } catch {
      setEnviando(false)
      setAbierto(false)
      onError()
    }
  }

  return (
    <>
      <button
        type="button"
        data-testid="cerrar-todas-sesiones"
        onClick={() => setAbierto(true)}
        className="flex w-full items-center gap-3 py-3 text-left leading-[normal]"
      >
        <span className="text-hc-red-600"><IcoSalir /></span>
        <span className="flex min-w-0 flex-1 flex-col gap-px">
          <span className="text-[14px] font-medium text-hc-red-600">{t('cerrarTodasSesiones.boton')}</span>
          <span className="text-[12px] text-hc-n-600">{t('cerrarTodasSesiones.detalle')}</span>
        </span>
      </button>
      <ConfirmModal
        open={abierto}
        onClose={() => { if (!enviando) setAbierto(false) }}
        onConfirm={() => { void confirmar() }}
        title={t('cerrarTodasSesiones.tituloDialogo')}
        message={t('cerrarTodasSesiones.mensajeDialogo')}
        confirmLabel={t('cerrarTodasSesiones.confirmar')}
        cancelLabel={t('cerrarTodasSesiones.cancelar')}
        loading={enviando}
      />
    </>
  )
}
