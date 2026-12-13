import { Link } from 'react-router-dom'
import { motion } from 'framer-motion'
import { useTranslation } from 'react-i18next'
import { EmpresaIcon } from './perfilIcons'

/** Tarjeta «¿Tenés un negocio?» del comprador en Mi cuenta. Mismo estilo que EmpresaCard. */
export default function AbrirNegocioCard({ ruta }: { ruta: string }) {
  const { t } = useTranslation()
  return (
    <motion.div
      initial={{ opacity: 0, y: 16 }}
      animate={{ opacity: 1, y: 0 }}
      data-testid="tarjeta-abrir-negocio"
      className="rounded-2xl border p-5 flex flex-wrap items-center justify-between gap-4"
      style={{ backgroundColor: 'var(--hc-surface)', borderColor: 'var(--hc-border)' }}
    >
      <div className="flex items-center gap-3">
        <div className="w-10 h-10 rounded-xl flex items-center justify-center shrink-0"
          style={{ backgroundColor: 'color-mix(in srgb, var(--hc-accent) 15%, transparent)' }}>
          <EmpresaIcon />
        </div>
        <div>
          <p className="text-sm font-semibold" style={{ color: 'var(--hc-text)' }}>{t('abrirNegocioCuenta.titulo')}</p>
          <p className="text-xs mt-0.5" style={{ color: 'var(--hc-muted)' }}>{t('abrirNegocioCuenta.texto')}</p>
        </div>
      </div>
      <Link
        to={ruta}
        className="inline-flex min-h-11 items-center justify-center rounded-lg px-4 text-sm font-semibold transition-opacity hover:opacity-80 shrink-0"
        style={{ backgroundColor: 'var(--hc-accent)', color: '#fff' }}
      >
        {t('abrirNegocioCuenta.boton')}
      </Link>
    </motion.div>
  )
}
