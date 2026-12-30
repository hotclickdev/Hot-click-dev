import { motion, AnimatePresence } from 'framer-motion'
import { useTranslation } from 'react-i18next'
import { ContenidoBarraCookies, type BarraCookiesProps } from './BarraCookies'
import { MARCO_BARRA_COOKIES } from './marcoBarraCookies'

/**
 * Entrada desde abajo. Se anima la propia `section` fija: si la animara un ancestro, su `transform` cambiaría el bloque
 * contenedor del `fixed` y al terminar el banner saltaría (layout shift ~0.2 en móvil, F5-002).
 */
const ANIMACION_BARRA = {
  initial: { y: 40, opacity: 0 },
  animate: { y: 0, opacity: 1 },
  exit: { y: 40, opacity: 0 },
  transition: { type: 'spring', stiffness: 300, damping: 30 },
} as const

/** Va aparte de `CookieBanner` para que framer-motion no entre al JS inicial. */
export default function BarraCookiesAnimada({ visible, ...props }: BarraCookiesProps & Readonly<{ visible: boolean }>) {
  const { t } = useTranslation()
  return (
    <AnimatePresence>
      {visible && (
        <motion.section key="banner-cookies" {...ANIMACION_BARRA} aria-label={t('cookies.title')} {...MARCO_BARRA_COOKIES}>
          <ContenidoBarraCookies {...props} />
        </motion.section>
      )}
    </AnimatePresence>
  )
}
