import { useTranslation } from 'react-i18next'
import { Boton, IconoEstado } from './ui'

type Props = {
  /** Inicio del panel del plan (`/emprendedor`, `/pyme`, `/negocio-plus`). */
  inicio: string
  ayuda: string
}

/** 404 dentro del panel: va dentro del shell, así el vendedor conserva su menú (F2-25). */
export default function RutaNoEncontradaPage({ inicio, ayuda }: Readonly<Props>) {
  const { t } = useTranslation()
  return (
    <main className="mx-auto max-w-md px-5 pb-8 pt-[60px] text-center">
      <IconoEstado variante="alerta" />
      <h1 className="font-display text-xl font-bold">{t('admin.vendedor.rutaNoEncontrada.titulo')}</h1>
      <p className="mt-2 text-sm text-hc-muted">{t('admin.vendedor.rutaNoEncontrada.texto')}</p>
      <div className="mt-8 flex flex-col gap-3">
        <Boton to={inicio}>{t('admin.vendedor.rutaNoEncontrada.irInicio')}</Boton>
        <Boton variante="contorno" to={ayuda}>{t('admin.vendedor.rutaNoEncontrada.ayuda')}</Boton>
      </div>
    </main>
  )
}
