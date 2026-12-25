import { motion, AnimatePresence } from 'framer-motion'
import { ContenidoToast } from './ContenidoToast'
import { marcoToast, type ListaToastsProps } from './marcoToast'

const CLASICA = {
  initial: { opacity: 0, y: 24, scale: 0.97 },
  animate: { opacity: 1, y: 0, scale: 1 },
  exit: { opacity: 0, y: 24, scale: 0.97 },
  transition: { duration: 0.2, ease: 'easeOut' },
} as const

const FIGMA = {
  initial: { opacity: 0, y: 16 },
  animate: { opacity: 1, y: 0 },
  exit: { opacity: 0, y: 16 },
  transition: { duration: 0.18, ease: 'easeOut' },
} as const

/** Toasts con entrada y salida animadas. Va aparte de `Toast.tsx` para que framer-motion no entre al JS inicial. */
export default function ListaToastsAnimada({ toasts, onCerrar }: ListaToastsProps) {
  return (
    <AnimatePresence>
      {toasts.map((t) => (
        <motion.div key={t.id} {...(t.variante === 'figma' ? FIGMA : CLASICA)} {...marcoToast(t)}>
          <ContenidoToast t={t} onCerrar={onCerrar} />
        </motion.div>
      ))}
    </AnimatePresence>
  )
}
