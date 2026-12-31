import { useEffect, useState, type ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router-dom'
import { motion, useReducedMotion } from 'framer-motion'
import BrandLogo from '@/components/ui/BrandLogo'
import EnlacePrimario from '../ui/EnlacePrimario'
import AvisoFaltaUbicacion from '../ui/AvisoFaltaUbicacion'
import AvisoFacturaHotclick from '@/prototipo/compartido/AvisoFacturaHotclick'
import AvisoFacturaPedidos from '@/prototipo/compartido/AvisoFacturaPedidos'
import { RUTA_EMPRENDEDOR } from '../constants'
import { usePuedeRutaEmprendedor } from '../capacidadEmprendedor'
import { consolaService } from '@/pages/plataforma/consola'
import { RUTA_ONBOARDING_RAPIDO, onboardingPendiente } from '@/pages/plataforma/tiendaRapida'
import GuiaTiendaLista from '@/features/guiaTienda/GuiaTiendaLista'
import NegocioPertenenciaChip from '@/prototipo/compartido/NegocioPertenenciaChip'
import OnboardingPrimeraVez from '@/prototipo/compartido/OnboardingPrimeraVez'
import TarjetaTrialCard from '@/features/billing/TarjetaTrialCard'
import { useEncargosPendientesCount } from '@/features/encargos/useEncargos'
import EntradaPagina from '@/prototipo/compartido/motion/EntradaPagina'
import { ListaStagger, ItemListaStagger } from '@/prototipo/compartido/motion/ListaStagger'
import { EASE_PREMIUM } from '@/prototipo/compartido/motion/formularioMotionTokens'

const ACCIONES_BASE = [
  { to: `${RUTA_EMPRENDEDOR}/productos`, segmento: 'productos' },
  { to: `${RUTA_EMPRENDEDOR}/encargos`, segmento: 'encargos', conBadge: true },
  { to: `${RUTA_EMPRENDEDOR}/recoleccion`, segmento: 'recoleccion' },
  { to: `${RUTA_EMPRENDEDOR}/reportes`, segmento: 'reportes' },
  { to: `${RUTA_EMPRENDEDOR}/opciones`, segmento: 'opciones' },
] as const

/**
 * Paso 1 Menú Principal (Figma 3:2).
 */
export default function MenuPage() {
  const { data: pendientesEncargos = 0 } = useEncargosPendientesCount()
  const { t } = useTranslation()
  const puedeRuta = usePuedeRutaEmprendedor()
  const [armarTienda, setArmarTienda] = useState(false)

  useEffect(() => {
    let vivo = true
    // 404 = el negocio no vino de un enlace de asignación: no se muestra nada.
    consolaService.onboardingRapido()
      .then((r) => { if (vivo) setArmarTienda(onboardingPendiente(r.data)) })
      .catch(() => { /* sin onboarding de negocio rápido */ })
    return () => { vivo = false }
  }, [])

  return (
    <main className="flex min-h-[calc(100dvh-4rem)] flex-col items-center gap-2 px-6 pb-10 pt-4 md:max-w-[480px] md:items-stretch md:px-16 md:py-12">
      <EntradaPagina className="flex w-full flex-col items-center gap-2 md:items-stretch">
        <HeroMarca />
        <AvisoFaltaUbicacion className="mb-2" />
        <AvisoFacturaHotclick to={`${RUTA_EMPRENDEDOR}/opciones/cobro?tab=factura`} className="mb-2" />
        <AvisoFacturaPedidos to={`${RUTA_EMPRENDEDOR}/opciones/cobro?tab=pedidos`} className="mb-2" />
        <GuiaTiendaLista planPanel="emprendedor" basePath={RUTA_EMPRENDEDOR} />
        <OnboardingPrimeraVez rol="emprendedor" />
        <div className="mb-2 w-full empty:hidden"><TarjetaTrialCard /></div>
        <ListaStagger className="flex w-full flex-col gap-2">
          {armarTienda && (
            <ItemMenu>
              <Link
                to={RUTA_ONBOARDING_RAPIDO}
                data-mm="seller-menu-negocio-rapido"
                className="relative flex h-[54px] w-full items-center justify-center rounded-[14px] border border-hc-border bg-hc-surface text-sm font-bold"
              >
                {t('negocioRapido.menu.armarTienda')}
              </Link>
            </ItemMenu>
          )}
          {ACCIONES_BASE.filter((accion) => puedeRuta(accion.to)).map((accion) => (
            <ItemMenu key={accion.to}>
              <Link
                to={accion.to}
                data-mm={accion.to.includes('/productos') ? 'seller-menu-productos' : undefined}
                className="relative flex h-[54px] w-full items-center justify-center rounded-[14px] border border-hc-border bg-hc-surface text-sm font-bold"
              >
                {t(`admin.vendedor.menu.acciones.${accion.segmento}.titulo`)}
                {'conBadge' in accion && accion.conBadge && pendientesEncargos > 0 ? (
                  <span className="absolute right-4 flex size-6 items-center justify-center rounded-full bg-hc-primary-boton text-[11px] font-bold text-white">
                    {pendientesEncargos > 99 ? '99+' : pendientesEncargos}
                  </span>
                ) : null}
              </Link>
            </ItemMenu>
          ))}
          {puedeRuta(`${RUTA_EMPRENDEDOR}/pos`) && (
            <ItemMenu>
              <EnlacePrimario to={`${RUTA_EMPRENDEDOR}/pos`} variante="oscuro" dataMm="seller-menu-pos">
                {t('admin.vendedor.menu.abrirCaja')}
              </EnlacePrimario>
            </ItemMenu>
          )}
          {puedeRuta(`${RUTA_EMPRENDEDOR}/pedidos`) && (
            <ItemMenu>
              <Link
                to={`${RUTA_EMPRENDEDOR}/pedidos`}
                data-mm="seller-menu-pedidos"
                className="flex min-h-11 w-full items-center justify-center rounded-[14px] border border-hc-border py-4 text-sm font-bold"
              >
                {t('admin.vendedor.menu.verPedidos')}
              </Link>
            </ItemMenu>
          )}
        </ListaStagger>
      </EntradaPagina>
    </main>
  )
}

function ItemMenu({ children }: { children: ReactNode }) {
  const reduced = useReducedMotion() ?? false
  return (
    <ItemListaStagger className="w-full">
      <motion.div
        className="w-full"
        whileHover={reduced ? undefined : { y: -2 }}
        whileTap={reduced ? undefined : { scale: 0.98 }}
        transition={{ duration: 0.18, ease: EASE_PREMIUM }}
      >
        {children}
      </motion.div>
    </ItemListaStagger>
  )
}

function HeroMarca() {
  return (
    <div className="relative mb-2 flex w-full flex-col items-center pb-2 pt-3">
      <div
        className="pointer-events-none absolute top-1 size-28 rounded-full opacity-40"
        style={{ background: 'radial-gradient(circle, var(--hc-danger-bg), transparent 70%)' }}
        aria-hidden
      />
      <BrandLogo size={45} wordmarkSize={30} />
      <p className="mt-1 text-center text-[9px] font-medium tracking-[0.2em] text-hc-muted">
        OUTLET & MARKETPLACE
      </p>
      <div className="mt-3 hidden w-full max-w-xs md:block">
        <NegocioPertenenciaChip variante="card" />
      </div>
    </div>
  )
}
