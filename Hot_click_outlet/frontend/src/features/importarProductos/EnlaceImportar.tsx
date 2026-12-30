import { Link } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { BTN_CONTORNO } from '@/features/contenido/estilos'
import { useImportarDisponible } from './permiso'

/** Entrada a la importación desde «Mis Productos». No dibuja nada con el interruptor apagado o sin permiso. */
export default function EnlaceImportar({ to }: Readonly<{ to: string }>) {
  const { t } = useTranslation()
  if (!useImportarDisponible()) return null
  return <Link to={to} className={`${BTN_CONTORNO} mt-2 w-full`}>{t('importarProductos.entrada')}</Link>
}
