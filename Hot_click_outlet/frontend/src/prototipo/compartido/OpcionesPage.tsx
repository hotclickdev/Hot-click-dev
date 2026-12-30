import type { ReactNode } from 'react'
import { motion, useReducedMotion } from 'framer-motion'
import { useTranslation } from 'react-i18next'
import { FilaOpcion } from './ui'
import { useSellerPlan, useSellerRuta } from './SellerPlanContext'
import { extrasPlan } from './plan'
import useAuthStore from '@/store/authStore'
import MmGuiaToggle from './MmGuiaToggle'
import EntradaPagina from './motion/EntradaPagina'
import { ListaStagger, ItemListaStagger } from './motion/ListaStagger'
import { EASE_PREMIUM } from './motion/formularioMotionTokens'
import { useCerrarSesion } from '@/hooks/useCerrarSesion'
import { funcionesProximamente } from './proximamente'
import { usePuedeSegmento } from '@/utils/capacidades'
import { copilotoNegocioActivo, etiquetasActivo } from '@/config/featureFlags'
import { filasOpciones } from './opcionesFilas'

/**
 * Opciones de cuenta (Figma 61:467). Sin repetir lo del menú lateral (ver opcionesFilas.ts). Empleado: sin Mi dinero,
 * Equipo, Datos del negocio ni Tu plan (capacidades del servidor).
 */
export default function OpcionesPage() {
  const { t } = useTranslation()
  const plan = useSellerPlan()
  const proximamente = funcionesProximamente(plan.id)
  const ruta = useSellerRuta()
  const puedeSeg = usePuedeSegmento()
  const cerrarSesionCompleta = useCerrarSesion()
  const userName = useAuthStore((s) => s.userName) ?? plan.usuario

  function cerrarSesion() {
    cerrarSesionCompleta()
  }

  return (
    <main className="px-5 pb-8 pt-[60px] md:px-12 md:py-12">
      <EntradaPagina>
        <h1 className="font-display text-[22px] font-bold text-hc-text md:text-[28px]">{t('admin.vendedor.opciones.titulo')}</h1>
        <p className="mt-0.5 text-xs text-hc-muted md:text-sm">{t('admin.vendedor.opciones.subtitulo')}</p>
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
          {filasOpciones(extrasPlan(plan), {
            etiquetas: etiquetasActivo(),
            copiloto: copilotoNegocioActivo(),
          }).filter((f) => puedeSeg(f.seg)).map((f) => (
            <ItemFila key={f.seg} className={f.soloMovil ? 'md:hidden' : undefined}>
              <FilaOpcion
                to={ruta(f.seg)}
                label={t(`admin.vendedor.opciones.filas.${f.seg}`, { defaultValue: f.label })}
                dataMm={f.dataMm}
              />
            </ItemFila>
          ))}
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
            <FilaOpcion label={t('admin.vendedor.opciones.filas.cerrarSesion')} peligro onClick={cerrarSesion} />
          </ItemFila>
        </ListaStagger>
      </EntradaPagina>
    </main>
  )
}

function ItemFila({ children, className }: { children: ReactNode; className?: string }) {
  const reduced = useReducedMotion() ?? false
  return (
    <ItemListaStagger className={className}>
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
