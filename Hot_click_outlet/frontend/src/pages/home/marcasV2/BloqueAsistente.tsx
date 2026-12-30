import { useTranslation } from 'react-i18next'
import useChatStore from '@/store/chatStore'
import TarjetaAsistente from '@/pages/home/compra/TarjetaAsistente'
import { NumeroBloque } from './NumeroBloque'

/** Bloque 2 de la pestaña Marcas: el asistente que ya existía, reubicado entre Colecciones y el mapa. */
export default function BloqueAsistente() {
  const { t } = useTranslation()
  const abrirChat = useChatStore((s) => s.open)
  return (
    <section aria-labelledby="marcas-asistente" className="flex flex-col gap-3">
      <h2 id="marcas-asistente" className="flex items-center gap-2 font-display text-[18px] font-bold leading-[23px] text-hc-n-900 lg:text-[20px]">
        <NumeroBloque n={2} />
        {t('marcasV2.asistenteTitulo')}
      </h2>
      <TarjetaAsistente variante="hero" onPreguntar={(texto) => abrirChat(texto)} />
    </section>
  )
}
