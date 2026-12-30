import { Link } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { HotClickMark } from '@/components/ui/BrandLogo'
import EntradaPagina from './motion/EntradaPagina'

/** Estado honesto de «Consultas con Hot» mientras el copiloto de negocios no está disponible: sin cifras ni chat falso. */
export default function ConsultasMuyPronto({ volverA }: { volverA: string }) {
  const { t } = useTranslation()
  const p = 'admin.vendedor.consultas.'
  return (
    <EntradaPagina className="flex min-h-dvh flex-col">
      <main className="flex min-h-dvh flex-col">
        <header className="flex items-center gap-3 border-b border-hc-border px-5 pb-3 pt-14">
          <Link to={volverA} className="flex size-11 items-center justify-center text-xl font-bold" aria-label={t(`${p}volver`)}>←</Link>
          <div className="flex size-9 items-center justify-center rounded-full bg-hc-surface"><HotClickMark className="" size={24} /></div>
          <h1 className="text-[15px] font-bold">{t(`${p}titulo`)}</h1>
        </header>
        <section className="flex flex-1 flex-col items-center justify-center gap-4 px-6 py-10 text-center" aria-labelledby="consultas-pronto">
          <span className="rounded-full border border-hc-border px-3 py-1 text-xs font-semibold">{t(`${p}pronto`)}</span>
          <h2 id="consultas-pronto" className="text-xl font-bold">{t(`${p}titulo`)} — {t(`${p}pronto`).toLowerCase()}</h2>
          <p className="max-w-sm text-sm text-hc-muted">{t(`${p}desc`)}</p>
          <Link to="/contacto" className="inline-flex min-h-11 items-center rounded-full bg-hc-primary-boton px-5 text-sm font-semibold text-white hover:bg-hc-primary-boton-hover active:bg-hc-primary-boton-press">
            {t(`${p}soporte`)}
          </Link>
        </section>
      </main>
    </EntradaPagina>
  )
}
