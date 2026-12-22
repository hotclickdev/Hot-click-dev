import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { equipoService } from '@/services/equipoService'
import { useToast } from '@/components/ui/Toast'
import {
  mensajeErrorEquipo,
  useTextoRolEquipo,
  type InvitacionPendiente,
} from '@/pages/admin/equipo/equipoHelpers'
import ConfirmacionEquipo from './ConfirmacionEquipo'
import { fechaVencimientoInvitacion, nombreVisibleMiembro } from './equipoConfirmacionHelpers'

type Props = Readonly<{
  invitaciones: readonly InvitacionPendiente[]
  /** Vuelve a pedir la lista: al reenviar cambia el id y el vencimiento. */
  onCambio: () => void
}>

/** R-019: invitaciones que todavía no aceptaron, con reenviar y cancelar. */
export default function EquipoInvitaciones({ invitaciones, onCambio }: Props) {
  const { t } = useTranslation()
  if (invitaciones.length === 0) return null
  return (
    <section className="mt-8" aria-label={t('equipoPanel.pendientesTitulo')} data-mm="seller-equipo-invitaciones">
      <h2 className="text-sm font-semibold md:text-[15px]">{t('equipoPanel.pendientesTitulo')}</h2>
      <p className="mt-1 text-xs text-hc-muted">{t('equipoPanel.pendientesAyuda')}</p>
      <ul className="mt-3 flex flex-col gap-3">
        {invitaciones.map((inv) => (
          <li key={String(inv.id)}>
            <FilaInvitacion invitacion={inv} onCambio={onCambio} />
          </li>
        ))}
      </ul>
    </section>
  )
}

function FilaInvitacion({ invitacion, onCambio }: Readonly<{ invitacion: InvitacionPendiente; onCambio: () => void }>) {
  const { t, i18n } = useTranslation()
  const toast = useToast()
  const textoRol = useTextoRolEquipo()
  const [confirmando, setConfirmando] = useState(false)
  const [guardando, setGuardando] = useState(false)
  const nombre = nombreVisibleMiembro(invitacion)
  const rol = textoRol(invitacion.rolEnEmpresa).label
  const vence = fechaVencimientoInvitacion(invitacion.venceEn, i18n.language === 'es' ? 'es-CR' : i18n.language)

  async function ejecutar(accion: () => Promise<unknown>, claveOk: string, claveError: string) {
    setGuardando(true)
    try {
      await accion()
      toast({ message: t(claveOk, { nombre }), type: 'success' })
      setConfirmando(false)
      onCambio()
    } catch (err: unknown) {
      toast({ message: mensajeErrorEquipo(err, t(claveError)), type: 'error' })
    } finally {
      setGuardando(false)
    }
  }

  if (confirmando) {
    return (
      <ConfirmacionEquipo
        nombre={nombre}
        detalle={invitacion.correo}
        pregunta={t('equipoPanel.revocarPregunta')}
        confirmar={t('equipoPanel.revocarConfirmar')}
        cancelar={t('equipoPanel.volver')}
        guardando={guardando}
        onConfirmar={() => void ejecutar(
          () => equipoService.revocarInvitacion(invitacion.id), 'equipoPanel.revocada', 'equipoPanel.revocarError',
        )}
        onCancelar={() => setConfirmando(false)}
      />
    )
  }

  return (
    <div className="flex flex-wrap items-center gap-x-3 gap-y-1 rounded-[10px] border border-dashed border-hc-border bg-hc-surface p-3.5 md:px-4 md:py-3">
      <div className="min-w-0 flex-1 basis-40">
        <p className="truncate text-sm font-semibold md:text-[15px]">{nombre}</p>
        {invitacion.correo && invitacion.correo !== nombre ? (
          <p className="truncate text-xs text-hc-muted md:text-[13px]">{invitacion.correo}</p>
        ) : null}
        <p className="text-xs text-hc-muted md:text-[13px]">
          {rol}
          {vence ? ` · ${t('equipoPanel.vence', { fecha: vence })}` : ''}
        </p>
      </div>
      <span className="shrink-0 rounded-md bg-[var(--hc-surface-2)] px-2.5 py-1 text-[10px] font-semibold text-hc-muted md:text-xs">
        {t('equipoPanel.estadoPendiente')}
      </span>
      <button
        type="button"
        disabled={guardando}
        aria-label={t('equipoPanel.reenviarA', { nombre })}
        onClick={() => void ejecutar(
          () => equipoService.reenviarInvitacion(invitacion.id), 'equipoPanel.reenviada', 'equipoPanel.reenviarError',
        )}
        className="min-h-11 shrink-0 px-2 text-xs font-semibold text-hc-primary-text disabled:opacity-40"
      >
        {t('equipoPanel.reenviar')}
      </button>
      <button
        type="button"
        disabled={guardando}
        aria-label={t('equipoPanel.revocarA', { nombre })}
        onClick={() => setConfirmando(true)}
        className="min-h-11 shrink-0 px-2 text-xs font-semibold text-hc-danger disabled:opacity-40"
      >
        {t('equipoPanel.revocar')}
      </button>
    </div>
  )
}
