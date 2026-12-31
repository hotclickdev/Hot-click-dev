import { lazy, Suspense, useEffect } from 'react'
import { useTranslation } from 'react-i18next'
import { ChatBubbleLeftRightIcon } from '@heroicons/react/24/outline'
import type { PlanConfig } from '@/prototipo/compartido/plan'
import useAuthStore from '@/store/authStore'
import useAsesorStore from './asesorStore'
import { useAsesorVisible } from './useAsesor'

const AsesorCajon = lazy(() => import('./AsesorCajon'))

type Props = {
  plan: PlanConfig
  /** La pantalla tiene barra inferior en móvil: el botón flotante va encima. */
  conNav: boolean
}

/** Botón flotante (móvil) y cajón del Asesor. Con el interruptor apagado, o si no es el dueño, no dibuja nada. */
export default function AsesorMontaje(props: Props) {
  return useAsesorVisible() ? <Asesor {...props} /> : null
}

function Asesor({ plan, conNav }: Props) {
  const { t } = useTranslation()
  const clave = useAuthStore((s) => `${s.userId ?? ''}:${s.empresaId ?? ''}`)
  const abierto = useAsesorStore((s) => s.abierto)
  const abrir = useAsesorStore((s) => s.abrir)
  const claveActual = useAsesorStore((s) => s.clave)
  const asegurarSesion = useAsesorStore((s) => s.asegurarSesion)

  useEffect(() => { asegurarSesion(clave) }, [asegurarSesion, clave])

  return (
    <>
      <button
        type="button"
        onClick={abrir}
        aria-haspopup="dialog"
        aria-expanded={abierto}
        aria-label={t('asesor.abrir')}
        className={`fixed right-4 z-30 flex min-h-11 items-center gap-2 rounded-full border border-hc-border bg-hc-surface px-4 text-sm font-semibold text-[var(--hc-link)] shadow-[0_2px_6px_rgba(0,0,0,.1)] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--hc-focus-ring)] md:hidden ${
          conNav ? 'bottom-[calc(76px+env(safe-area-inset-bottom,0px))]' : 'bottom-[calc(16px+env(safe-area-inset-bottom,0px))]'
        }`}
      >
        <ChatBubbleLeftRightIcon className="size-5" aria-hidden />
        {t('asesor.nombre')}
      </button>
      {abierto && claveActual === clave ? (
        <Suspense fallback={null}><AsesorCajon plan={plan} /></Suspense>
      ) : null}
    </>
  )
}
