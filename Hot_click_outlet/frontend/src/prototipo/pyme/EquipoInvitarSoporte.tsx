import { useState } from 'react'
import type { FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { Boton, Campo } from '../compartido/ui'
import { equipoService } from '@/services/equipoService'
import { mensajeErrorEquipo } from '@/pages/admin/equipo/equipoHelpers'
import useAuthStore from '@/store/authStore'
import { useFocoAlMontar } from './useFocoAlMontar'

const CODIGO_2FA = /^\d{6}$/
const CORREO = /^[^\s@]+@[^\s@.]+(\.[^\s@.]+)+$/

/**
 * «Invitar miembro (soporte)»: solo para el administrador de la plataforma dentro de «Ver como el negocio».
 * Con modo escritura habilitado pide un código fresco de la app de autenticación; el servidor fija el rol Empleado
 * de solo lectura, deja el registro y avisa al dueño. En modo lectura solo explica cómo habilitarlo.
 */
export default function EquipoInvitarSoporte() {
  const { t } = useTranslation()
  const impersonando = useAuthStore((s) => s.impersonando)
  const modo = useAuthStore((s) => s.impersonacionModo)
  const [abierto, setAbierto] = useState(false)

  if (!impersonando) return null

  if (modo !== 'ESCRITURA') {
    return (
      <p role="note" className="mt-4 rounded-xl border border-hc-border bg-hc-surface-2 p-3 text-xs text-hc-muted md:text-[13px]">
        {t('equipoPanel.soporteLectura')}
      </p>
    )
  }
  if (!abierto) {
    return (
      <div className="mt-4">
        <Boton onClick={() => setAbierto(true)}>{t('equipoPanel.soporteInvitar')}</Boton>
      </div>
    )
  }
  return <FormularioSoporte onCerrar={() => setAbierto(false)} />
}

function FormularioSoporte({ onCerrar }: Readonly<{ onCerrar: () => void }>) {
  const { t } = useTranslation()
  const ref = useFocoAlMontar<HTMLElement>()
  const [nombre, setNombre] = useState('')
  const [correo, setCorreo] = useState('')
  const [telefono, setTelefono] = useState('')
  const [codigo, setCodigo] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [enviando, setEnviando] = useState(false)
  const [enviada, setEnviada] = useState(false)

  async function enviar(e: FormEvent) {
    e.preventDefault()
    if (!nombre.trim()) return setError(t('equipoPanel.soporteErrorNombre'))
    if (!CORREO.test(correo.trim())) return setError(t('equipoPanel.soporteErrorCorreo'))
    if (!CODIGO_2FA.test(codigo.trim())) return setError(t('equipoPanel.soporteErrorCodigo'))
    setError(null)
    setEnviando(true)
    try {
      await equipoService.invitarComoSoporte({
        nombre: nombre.trim(),
        correo: correo.trim(),
        ...(telefono.trim() && { telefono: telefono.trim() }),
        codigo2fa: codigo.trim(),
      })
      setEnviada(true)
    } catch (err: unknown) {
      setCodigo('')
      setError(mensajeErrorEquipo(err, t('equipoPanel.soporteError')))
    } finally {
      setEnviando(false)
    }
  }

  if (enviada) {
    return (
      <div role="status" className="mt-4 rounded-xl border border-hc-border bg-hc-surface p-4 text-sm md:max-w-lg">
        <p className="font-semibold">{t('equipoPanel.soporteEnviadaTitulo')}</p>
        <p className="mt-1 text-hc-muted">{t('equipoPanel.soporteEnviadaMensaje', { nombre: nombre.trim() })}</p>
        <div className="mt-3"><Boton onClick={onCerrar}>{t('equipoPanel.volverLista')}</Boton></div>
      </div>
    )
  }

  return (
    <section
      ref={ref}
      tabIndex={-1}
      aria-label={t('equipoPanel.soporteTitulo')}
      className="mt-4 rounded-xl border border-hc-border bg-hc-surface p-4 md:max-w-lg"
    >
      <p className="text-sm font-semibold">{t('equipoPanel.soporteTitulo')}</p>
      <p className="mt-2 text-xs text-hc-muted md:text-[13px]">{t('equipoPanel.soporteAviso')}</p>
      <form onSubmit={(e) => void enviar(e)} noValidate className="mt-4 flex flex-col gap-3">
        <Campo etiqueta={t('equipoPanel.nombre')} value={nombre} onChange={setNombre} maxLength={150} />
        <Campo etiqueta={t('equipoPanel.correo')} type="email" value={correo} onChange={setCorreo} maxLength={150} />
        <Campo etiqueta={t('equipoPanel.telefono')} type="tel" value={telefono} onChange={setTelefono} maxLength={30} />
        <Campo
          etiqueta={t('equipoPanel.soporteCodigo')}
          value={codigo}
          onChange={(v) => setCodigo(v.replace(/\D/g, '').slice(0, 6))}
          maxLength={6}
          autoComplete="one-time-code"
          inputMode="numeric"
        />
        <p className="-mt-1 text-xs text-hc-muted">{t('equipoPanel.soporteCodigoAyuda')}</p>
        {error ? <p role="alert" className="text-sm font-medium text-hc-danger">{error}</p> : null}
        <Boton type="submit" disabled={enviando}>
          {enviando ? t('equipoPanel.soporteEnviando') : t('equipoPanel.soporteEnviar')}
        </Boton>
        <button
          type="button"
          className="min-h-11 text-sm font-semibold text-hc-muted transition-opacity hover:opacity-80"
          onClick={onCerrar}
          disabled={enviando}
        >
          {t('equipoPanel.cancelar')}
        </button>
      </form>
    </section>
  )
}
