import type { ReactNode } from 'react'
import { motion, useReducedMotion } from 'framer-motion'
import { useTranslation } from 'react-i18next'
import { FilaOpcion } from './ui'
import { useSellerPlan, useSellerRuta } from './SellerPlanContext'
import useAuthStore from '@/store/authStore'
import MmGuiaToggle from './MmGuiaToggle'
import EntradaPagina from './motion/EntradaPagina'
import { ListaStagger, ItemListaStagger } from './motion/ListaStagger'
import { EASE_PREMIUM } from './motion/formularioMotionTokens'
import { useCerrarSesion } from '@/hooks/useCerrarSesion'
import { funcionesProximamente } from './proximamente'

/**
 * Opciones de cuenta (Figma 61:467). Extra: Equipo vs Sucursales.
 */
export default function OpcionesPage() {
  const plan = useSellerPlan()
  const { t } = useTranslation()
  const proximamente = funcionesProximamente(plan.id)
  const ruta = useSellerRuta()
  const cerrarSesionCompleta = useCerrarSesion()
  const userName = useAuthStore((s) => s.userName) ?? plan.usuario

  function cerrarSesion() {
    cerrarSesionCompleta()
  }

  return (
    <main className="px-5 pb-8 pt-[60px] md:px-12 md:py-12">
      <EntradaPagina>
        <h1 className="font-display text-[22px] font-bold text-hc-text md:text-[28px]">Opciones</h1>
        <p className="mt-0.5 text-xs text-hc-muted md:text-sm">Configuración de tu cuenta</p>
        <div className="mt-6 flex items-center gap-3 rounded-[14px] bg-hc-surface-2 p-3.5 md:max-w-[760px]">
          <div className="flex size-11 items-center justify-center rounded-full bg-hc-primary-boton text-base font-bold text-white">
            {userName.slice(0, 1).toUpperCase()}
          </div>
          <div>
            <p className="text-sm font-medium">{userName}</p>
            <p className="text-[11px] text-hc-muted">{plan.planLabel}</p>
          </div>
        </div>
        <div className="mt-6 md:max-w-[760px]">
          <MmGuiaToggle />
        </div>
        <ListaStagger className="mt-4 md:max-w-[760px]">
          <ItemFila>
            <FilaOpcion to={ruta('perfil')} label="Editar perfil" />
          </ItemFila>
          <ItemFila>
            <FilaOpcion to={ruta('notificaciones')} label="Notificaciones" />
          </ItemFila>
          <ItemFila>
            <FilaOpcion to={ruta('cobro')} label="Mi dinero" />
          </ItemFila>
          <ItemFila>
            <FilaOpcion to={ruta('telegram')} label="Telegram" />
          </ItemFila>
          <ItemFila>
            <FilaOpcion to={ruta('ayuda')} label="Ayuda y soporte" />
          </ItemFila>
          <ItemFila>
            <FilaOpcion to={ruta('consultas')} label="Consultas con Hot" />
          </ItemFila>
          <ItemFila>
            <FilaOpcion to={ruta(plan.extraOpcion.to)} label={plan.extraOpcion.label} />
          </ItemFila>
          <ItemFila>
            <FilaOpcion to={ruta('bodegas')} label="Mis bodegas" />
          </ItemFila>
          <ItemFila>
            <FilaOpcion to={ruta('recoleccion')} label="Recolección y entrega" />
          </ItemFila>
          <ItemFila>
            <FilaOpcion to={ruta('negocio')} label="Datos de tu negocio" dataMm="seller-opciones-negocio" />
          </ItemFila>
          <ItemFila>
            <FilaOpcion to={ruta('plan')} label="Tu plan" />
          </ItemFila>
          {proximamente.map((f) => (
            <ItemFila key={f}>
              <div
                className="flex min-h-14 w-full items-center justify-between gap-2 border-b border-hc-border text-hc-muted"
                aria-disabled="true"
                data-testid={`proximamente-${f}`}
              >
                <span className="text-sm font-medium">{t(`opcionesProximamente.${f}`)}</span>
                <span className="rounded-[5px] bg-hc-surface-2 px-2 py-0.5 text-[10px] font-bold text-hc-muted">
                  {t('opcionesProximamente.etiqueta')}
                </span>
              </div>
            </ItemFila>
          ))}
          <ItemFila>
            <FilaOpcion label="Cerrar sesión" peligro onClick={cerrarSesion} />
          </ItemFila>
        </ListaStagger>
      </EntradaPagina>
    </main>
  )
}

function ItemFila({ children }: { children: ReactNode }) {
  const reduced = useReducedMotion() ?? false
  return (
    <ItemListaStagger>
      <motion.div
        whileHover={reduced ? undefined : { x: 3 }}
        whileTap={reduced ? undefined : { scale: 0.99 }}
        transition={{ duration: 0.18, ease: EASE_PREMIUM }}
      >
        {children}
      </motion.div>
    </ItemListaStagger>
  )
}
