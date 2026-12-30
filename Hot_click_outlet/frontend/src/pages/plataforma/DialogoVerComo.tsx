import { useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import Modal from '@/components/ui/Modal'
import { MOTIVO_ESCRITURA_MIN } from '@/components/ImpersonacionBanner'
import { adminService } from '@/services/orderService'
import useAuthStore from '@/store/authStore'
import type { AuthResponse } from '@/types/auth'
import { prefijoPorPlan } from '@/utils/planPaths'
import { BOTON_PRIMARIO, CAMPO } from './piezas'

type Props = Readonly<{ id: string; plan: string; abierto: boolean; onCerrar: () => void }>

/** Pide el motivo una sola vez y entra a «Ver como el negocio» ya en modo escritura. */
export function DialogoVerComo({ id, plan, abierto, onCerrar }: Props) {
  const { t } = useTranslation()
  const navigate = useNavigate()
  const [motivo, setMotivo] = useState('')
  const [error, setError] = useState('')
  const [entrando, setEntrando] = useState(false)
  const valido = motivo.trim().length >= MOTIVO_ESCRITURA_MIN

  // El motivo y el aviso no se arrastran a la siguiente vez que se abre.
  function cerrar() {
    setMotivo('')
    setError('')
    onCerrar()
  }

  async function entrar() {
    if (!valido || entrando) return
    setEntrando(true)
    setError('')
    try {
      const { data } = await adminService.impersonarEmpresa(id, motivo.trim())
      if (!esSesion(data)) {
        setError(t('impersonacion.errorEntrar'))
        return
      }
      useAuthStore.getState().impersonar(data)
      navigate(prefijoPorPlan(plan))
    } catch (err) {
      console.error(err)
      setError(mensajeDe(err, t('impersonacion.errorEntrar')))
    } finally {
      setEntrando(false)
    }
  }

  return (
    <Modal open={abierto} onClose={cerrar} title={t('impersonacion.verComoTitulo')} size="sm">
      <form
        className="flex flex-col gap-3 text-sm"
        onSubmit={(e) => {
          e.preventDefault()
          void entrar()
        }}
      >
        <p>{t('impersonacion.explicacionEscritura')}</p>
        <label className="block text-[13px] font-semibold text-hc-n-600">
          {t('impersonacion.motivo')}
          <textarea
            value={motivo}
            onChange={(e) => setMotivo(e.target.value)}
            maxLength={300}
            aria-describedby="ver-como-motivo-ayuda"
            className={`mt-1 min-h-20 py-2 ${CAMPO}`}
          />
        </label>
        <p id="ver-como-motivo-ayuda" className="text-xs text-hc-n-600">
          {t('impersonacion.motivoMin', { min: MOTIVO_ESCRITURA_MIN })}
        </p>
        {error && <p role="alert" className="text-sm font-semibold text-hc-primary-text">{error}</p>}
        <button type="submit" className={BOTON_PRIMARIO} disabled={!valido || entrando}>
          {entrando ? t('impersonacion.entrando') : t('impersonacion.entrar')}
        </button>
      </form>
    </Modal>
  )
}

function mensajeDe(err: unknown, fallo: string): string {
  const mensaje = (err as { response?: { data?: { message?: unknown } } } | null)?.response?.data?.message
  return typeof mensaje === 'string' && mensaje.trim() ? mensaje : fallo
}

function esSesion(data: unknown): data is AuthResponse {
  return !!data && typeof data === 'object' && typeof (data as AuthResponse).accessToken === 'string'
}
