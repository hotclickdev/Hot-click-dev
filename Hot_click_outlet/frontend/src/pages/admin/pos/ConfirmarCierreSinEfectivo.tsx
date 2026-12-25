import { useTranslation } from 'react-i18next'
import Modal from '@/components/ui/Modal'
import { formatMontoPos } from './posHelpers'
import { posUi } from './posApariencia'

type Props = {
  open: boolean
  /** Efectivo inicial + cobrado en efectivo durante el turno. */
  esperado: number
  guardando: boolean
  onCancelar: () => void
  onConfirmar: () => void
}

/** F2-12: cerrar con ₡0 es válido (caja vacía), pero se confirma porque también puede ser un conteo olvidado. */
export default function ConfirmarCierreSinEfectivo({ open, esperado, guardando, onCancelar, onConfirmar }: Readonly<Props>) {
  const { t } = useTranslation()
  const diferencia = 0 - esperado
  const filas = [
    { etiqueta: t('pos.caja.totalContado'), monto: 0 },
    { etiqueta: t('pos.caja.efectivoEsperado'), monto: esperado },
    { etiqueta: t('pos.caja.diferenciaDetalle'), monto: diferencia },
  ]
  const cancelar = () => { if (!guardando) onCancelar() }

  return (
    <Modal open={open} onClose={cancelar} title={t('pos.caja.sinEfectivoTitulo')} size="sm">
      <div className="space-y-4">
        <p className="text-sm" style={{ color: posUi.texto }}>{t('pos.caja.sinEfectivoTexto')}</p>
        <dl className="space-y-2 rounded-xl p-3 text-sm" style={{ backgroundColor: posUi.panel, border: `1px solid ${posUi.borde}` }}>
          {filas.map(({ etiqueta, monto }) => (
            <div key={etiqueta} className="flex justify-between gap-3">
              <dt style={{ color: posUi.muted }}>{etiqueta}</dt>
              <dd className="font-bold tabular-nums" style={{ color: posUi.texto }}>₡{formatMontoPos(monto)}</dd>
            </div>
          ))}
        </dl>
        {diferencia < 0 && (
          <p className="text-sm font-semibold" style={{ color: posUi.texto }}>
            {t('pos.caja.sinEfectivoFaltante', { monto: `₡${formatMontoPos(esperado)}` })}
          </p>
        )}
        <div className="flex flex-col-reverse gap-2 sm:flex-row sm:justify-end">
          <button type="button" onClick={cancelar} disabled={guardando}
            className="min-h-11 rounded-xl px-4 text-sm font-semibold disabled:opacity-50"
            style={{ backgroundColor: posUi.panel, color: posUi.texto, border: `1px solid ${posUi.borde}` }}>
            {t('pos.caja.volverAContar')}
          </button>
          <button type="button" onClick={onConfirmar} disabled={guardando}
            className="min-h-11 rounded-xl px-4 text-sm font-bold text-white disabled:opacity-50"
            style={{ backgroundColor: 'var(--hc-primary-boton)' }}>
            {guardando ? t('pos.caja.cerrando') : t('pos.caja.confirmarSinEfectivo')}
          </button>
        </div>
      </div>
    </Modal>
  )
}
