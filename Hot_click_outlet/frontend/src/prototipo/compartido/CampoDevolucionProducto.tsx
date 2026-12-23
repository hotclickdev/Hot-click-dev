import { useTranslation } from 'react-i18next'
import { Link } from 'react-router-dom'
import Interruptor from '@/components/ui/sistema/Interruptor'
import { RUTA_POLITICA_DEVOLUCION } from '@/legal/politicaDevolucion'

type Props = Readonly<{
  personalizado: boolean
  permite: boolean
  onChange: (permite: boolean) => void
}>

/**
 * Política del negocio por producto: ¿acepta cancelar o devolver con la preparación ya iniciada? Apagado por
 * defecto. En un personalizado no se elige: con la elaboración iniciada nunca se devuelve.
 */
export default function CampoDevolucionProducto({ personalizado, permite, onChange }: Props) {
  const { t } = useTranslation()
  return (
    <div className="rounded-xl border border-hc-border bg-hc-surface p-4">
      <div className="flex items-start justify-between gap-3">
        <div className="min-w-0">
          <p className="text-sm font-semibold text-hc-text">{t('politicaDevolucion.formulario.titulo')}</p>
          <p className="mt-1 text-xs text-hc-muted">
            {t(personalizado ? 'politicaDevolucion.formulario.personalizado' : permite ? 'politicaDevolucion.formulario.activo' : 'politicaDevolucion.formulario.inactivo')}
          </p>
        </div>
        {!personalizado && <Interruptor activo={permite} onCambio={onChange} etiqueta={t('politicaDevolucion.formulario.titulo')} />}
      </div>
      <p className="mt-2 text-xs text-hc-muted">
        {t('politicaDevolucion.formulario.nota')}{' '}
        <Link to={RUTA_POLITICA_DEVOLUCION} target="_blank" rel="noopener noreferrer" className="font-semibold text-hc-blue-600">
          {t('politicaDevolucion.verPolitica')}
        </Link>
      </p>
    </div>
  )
}
