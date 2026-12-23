import { useTranslation } from 'react-i18next'

type Props = Readonly<{ marcando: boolean; onIniciar: () => void }>

/** «Empezar a preparar»: avisa qué cambia para el cliente antes de tocar el botón. */
export default function IniciarPreparacion({ marcando, onIniciar }: Props) {
  const { t } = useTranslation()
  return (
    <div className="flex flex-col gap-2">
      <p className="text-[12px] leading-4 text-hc-n-600">{t('politicaDevolucion.preparar.ayuda')}</p>
      <button
        type="button"
        disabled={marcando}
        onClick={onIniciar}
        className="flex min-h-11 w-full items-center justify-center rounded-[12px] border border-hc-blue-600 bg-hc-n-0 px-4 text-[14px] font-semibold text-hc-blue-600 disabled:opacity-40"
      >
        {t('politicaDevolucion.preparar.boton')}
      </button>
    </div>
  )
}
