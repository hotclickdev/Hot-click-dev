import { motion } from 'framer-motion'
import { useTranslation } from 'react-i18next'
import type { CuentaElevada } from '@/types/auth'
import { EmpresaIcon } from './perfilIcons'
import { tituloAdministrar } from './administrarCuenta'

/**
 * google-cuenta-elevada: la cuenta elevada que entró con Google es comprador. Esta tarjeta de Mi cuenta ofrece entrar a
 * administrar, que exige la contraseña (y 2FA). Mismo estilo que AbrirNegocioCard.
 */
export default function AdministrarCuentaCard({ cuenta, onAdministrar, onElevar, exigeDosPasos = false }: {
  cuenta: CuentaElevada
  onAdministrar: () => void
  /** Solo cuenta ADMIN: abre «Entrar como administrador» (código de app, sin contraseña). Sin esto, entra con contraseña. */
  onElevar?: () => void
  /** Llegó acá porque el panel le pide la verificación en dos pasos: lo explica en lugar del texto habitual. */
  exigeDosPasos?: boolean
}) {
  const { t } = useTranslation()
  const conApp = cuenta === 'ADMIN' && !!onElevar
  const textoConApp = exigeDosPasos ? 'cuentaElevadaGoogle.exigeDosPasos' : 'cuentaElevadaGoogle.elevarTexto'
  return (
    <motion.div
      initial={{ opacity: 0, y: 16 }}
      animate={{ opacity: 1, y: 0 }}
      data-testid="tarjeta-administrar-cuenta"
      className="rounded-2xl border p-5 flex flex-wrap items-center justify-between gap-4"
      style={{ backgroundColor: 'var(--hc-surface)', borderColor: 'var(--hc-border)' }}
    >
      <div className="flex items-center gap-3">
        <div className="w-10 h-10 rounded-xl flex items-center justify-center shrink-0"
          style={{ backgroundColor: 'color-mix(in srgb, var(--hc-accent) 15%, transparent)' }}>
          <EmpresaIcon />
        </div>
        <div>
          <p className="text-sm font-semibold" style={{ color: 'var(--hc-text)' }}>{t(tituloAdministrar(cuenta))}</p>
          <p className="text-xs mt-0.5" style={{ color: 'var(--hc-muted)' }}>{t(conApp ? textoConApp :'cuentaElevadaGoogle.texto')}</p>
        </div>
      </div>
      <button
        type="button"
        onClick={conApp ? onElevar : onAdministrar}
        className="inline-flex min-h-11 items-center justify-center rounded-lg px-4 text-sm font-semibold transition-opacity hover:opacity-80 shrink-0"
        style={{ backgroundColor: 'var(--hc-accent)', color: '#fff' }}
      >
        {t(conApp ? 'cuentaElevadaGoogle.elevarBoton' : 'cuentaElevadaGoogle.boton')}
      </button>
    </motion.div>
  )
}
