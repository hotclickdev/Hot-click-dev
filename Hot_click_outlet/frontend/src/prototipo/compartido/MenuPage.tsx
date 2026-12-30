import type { ReactNode } from 'react'
import { Link } from 'react-router-dom'
import { motion, useReducedMotion } from 'framer-motion'
import { useTranslation } from 'react-i18next'
import BrandLogo from '@/components/ui/BrandLogo'
import useAuthStore from '@/store/authStore'
import { useEncargosPendientesCount } from '@/features/encargos/useEncargos'
import { Boton } from './ui'
import { useSellerPlan, useSellerRuta } from './SellerPlanContext'
import { verSucursales } from './menuRoles'
import OnboardingPrimeraVez from './OnboardingPrimeraVez'
import AvisoFacturaHotclick from './AvisoFacturaHotclick'
import AvisoFacturaPedidos from './AvisoFacturaPedidos'
import GuiaTiendaLista from '@/features/guiaTienda/GuiaTiendaLista'
import EntradaPagina from './motion/EntradaPagina'
import { SEGMENTO_DINERO_Y_PLAN, puedeSegmento, usePuedeSegmento } from '@/utils/capacidades'
import AvisoFaltaUbicacion from '@/prototipo/emprendedor/ui/AvisoFaltaUbicacion'
import { ListaStagger, ItemListaStagger } from './motion/ListaStagger'
import { EASE_PREMIUM } from './motion/formularioMotionTokens'

const ACCIONES = [
  { segmento: 'productos', titulo: 'PRODUCTOS SUBIDOS', detalle: 'Gestioná tu catálogo' },
  { segmento: 'encargos', titulo: 'ENCARGOS', detalle: 'Cotizá pedidos a medida', conBadge: true },
  { segmento: 'recoleccion', titulo: 'HOTCLICK LO LLEVA', detalle: 'HotClick pasa por tu paquete y lo entrega' },
  { segmento: 'reportes', titulo: 'VER REPORTES', detalle: 'Ventas y rendimiento' },
  { segmento: 'opciones', titulo: 'OPCIONES', detalle: 'Ajustes de tu negocio' },
] as const

type AccionMenu = {
  segmento: string
  titulo: string
  detalle: string
  conBadge?: boolean
}

/**
 * Menú principal PYME / Negocio Plus (Figma 305:229 / 305:636).
 * Una sola EntradaPagina; layouts móvil/desktop como variantes responsive.
 */
export default function MenuPage() {
  const { t } = useTranslation()
  const plan = useSellerPlan()
  const ruta = useSellerRuta()
  const puedeSeg = usePuedeSegmento()
  const userName = useAuthStore((s) => s.userName) ?? plan.usuario
  const { data: pendientesEncargos = 0 } = useEncargosPendientesCount()
  const userRole = useAuthStore((s) => s.userRole)
  const capacidades = useAuthStore((s) => s.capacidades)
  const esPlus = plan.id === 'negocioPlus'
  const verPos = puedeSegmento(capacidades, 'pos')
  const verPedidos = puedeSegmento(capacidades, 'pedidos')
  const acciones: AccionMenu[] = (esPlus && verSucursales(userRole) && puedeSegmento(capacidades, 'sucursales'))
    ? [
        ...ACCIONES.slice(0, 3),
        { segmento: 'sucursales', titulo: 'MIS SUCURSALES', detalle: 'Ventas e inventario del grupo' },
        ...ACCIONES.slice(3),
      ]
    : [...ACCIONES]
  const accionesVisibles = acciones.filter((accion) => puedeSegmento(capacidades, accion.segmento))

  return (
    <EntradaPagina>
      <div className="px-6 pt-6 empty:hidden md:px-12">
        {puedeSeg('bodegas') && <AvisoFaltaUbicacion to={ruta('bodegas/nueva')} className="mb-3" />}
        <AvisoFacturaHotclick to={`${ruta(SEGMENTO_DINERO_Y_PLAN)}?tab=factura`} />
        <AvisoFacturaPedidos to={`${ruta(SEGMENTO_DINERO_Y_PLAN)}?tab=pedidos`} />
        <GuiaTiendaLista planPanel={plan.id} basePath={plan.basePath} />
      </div>
      <div className="flex min-h-[calc(100dvh-4rem)] flex-col items-center px-6 pb-8 pt-[90px] md:hidden">
        <HeroMenu badge={plan.badge} />
        <OnboardingPrimeraVez rol={plan.id} />
        <ListaStagger className="mt-12 flex w-full flex-col gap-3">
          {accionesVisibles.map((accion) => (
            <ItemMenu key={accion.segmento}>
              {accion.conBadge ? (
                <Link
                  to={ruta(accion.segmento)}
                  className="relative flex min-h-[52px] w-full items-center justify-center rounded-[10px] border border-hc-border bg-hc-surface px-5 text-[15px] font-bold text-hc-text"
                >
                  {accion.titulo}
                  {pendientesEncargos > 0 ? (
                    <span className="absolute right-4 flex size-6 items-center justify-center rounded-full bg-hc-primary-boton text-[11px] font-bold text-white">
                      {pendientesEncargos > 99 ? '99+' : pendientesEncargos}
                    </span>
                  ) : null}
                </Link>
              ) : (
                <Boton
                  variante="contorno"
                  to={ruta(accion.segmento)}
                  dataMm={accion.segmento === 'productos' ? 'seller-menu-productos' : undefined}
                >
                  {accion.titulo}
                </Boton>
              )}
            </ItemMenu>
          ))}
          {verPos ? (
            <ItemMenu>
              <Boton variante="oscuro" to={ruta('pos')} dataMm="seller-menu-pos">
                Abrí la caja (POS)
              </Boton>
            </ItemMenu>
          ) : null}
          {verPedidos ? (
            <ItemMenu>
              <Boton variante="contorno" to={ruta('pedidos')} dataMm="seller-menu-pedidos">
                Mirá los pedidos
              </Boton>
            </ItemMenu>
          ) : null}
        </ListaStagger>
      </div>

      <div className="hidden px-12 py-12 md:block">
        <div className="mb-2">
          <span className="inline-flex rounded-[5px] bg-[var(--hc-danger-bg)] px-2.5 py-1 text-[10px] font-bold text-hc-primary-text">
            {plan.badge}
          </span>
        </div>
        <h1 className="font-display text-[30px] font-bold">Hola, {userName}</h1>
        <p className="mt-1 text-base text-hc-muted">{t('admin.vendedor.menu.asiVaTuTienda')}</p>
        <OnboardingPrimeraVez rol={plan.id} />
        <ListaStagger className={`mt-8 grid gap-6 ${esPlus ? 'grid-cols-2 xl:grid-cols-3' : 'grid-cols-2 lg:grid-cols-3'}`}>
          {accionesVisibles.map((accion) => (
            <ItemMenu key={accion.segmento}>
              <Link
                to={ruta(accion.segmento)}
                data-mm={accion.segmento === 'productos' ? 'seller-menu-productos' : undefined}
                className="relative block rounded-xl border border-hc-border bg-hc-surface p-6 transition-colors hover:border-hc-primary"
              >
                <p className="text-base font-bold">{accion.titulo}</p>
                <p className="mt-2 text-[13px] text-hc-muted">{accion.detalle}</p>
                {accion.conBadge && pendientesEncargos > 0 ? (
                  <span className="absolute right-4 top-4 flex size-6 items-center justify-center rounded-full bg-hc-primary-boton text-[11px] font-bold text-white">
                    {pendientesEncargos > 99 ? '99+' : pendientesEncargos}
                  </span>
                ) : null}
              </Link>
            </ItemMenu>
          ))}
        </ListaStagger>
        <ListaStagger className="mt-8 flex flex-wrap gap-5">
          {verPos ? (
            <ItemMenu>
              <Link
                to={ruta('pos')}
                data-mm="seller-menu-pos"
                className="flex min-h-[52px] min-w-[280px] items-center justify-center rounded-[10px] bg-hc-primary-boton hover:bg-hc-primary-boton-hover active:bg-hc-primary-boton-press px-5 text-[15px] font-bold text-white"
              >
                Abrí la caja (POS)
              </Link>
            </ItemMenu>
          ) : null}
          {verPedidos ? (
            <ItemMenu>
              <Link
                to={ruta('pedidos')}
                data-mm="seller-menu-pedidos"
                className="flex min-h-[52px] min-w-[280px] items-center justify-center rounded-[10px] border border-hc-border bg-hc-surface px-5 text-[15px] font-bold text-hc-text"
              >
                Mirá los pedidos
              </Link>
            </ItemMenu>
          ) : null}
        </ListaStagger>
      </div>
    </EntradaPagina>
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

function HeroMenu({ badge }: { badge: string }) {
  return (
    <div className="relative flex w-full flex-col items-center">
      <div
        className="pointer-events-none absolute left-1/2 top-6 size-[120px] -translate-x-1/2 rounded-full opacity-70"
        style={{ background: 'radial-gradient(circle, var(--hc-danger-bg), transparent 70%)' }}
        aria-hidden
      />
      <BrandLogo size={45} wordmarkSize={30} />
      <div className="mt-2">
        <span className="inline-flex rounded-[5px] bg-[var(--hc-danger-bg)] px-2.5 py-1 text-[9px] font-bold text-hc-primary-text">
          {badge}
        </span>
      </div>
      <p className="mt-2 text-center text-[9px] font-medium tracking-[0.18em] text-hc-muted">
        OUTLET & MARKETPLACE
      </p>
    </div>
  )
}
