import { useTranslation } from 'react-i18next'
import useChatStore from '@/store/chatStore'
import TarjetaAsistente from '@/pages/home/compra/TarjetaAsistente'

/** El asistente en la pestaña Marcas: consultas de ejemplo que abren el chat con el texto escrito. */
export default function BloqueAsistente() {
  const { t } = useTranslation()
  const abrirChat = useChatStore((s) => s.open)
  return (
    <section aria-labelledby="marcas-asistente" className="flex flex-col gap-3">
      <h2 id="marcas-asistente" className="font-display text-[18px] font-bold leading-[23px] text-hc-n-900 lg:text-[22px] lg:leading-[28px]">{t('marcasV2.asistenteTitulo')}</h2>
      <TarjetaAsistente variante="hero" onPreguntar={(texto) => abrirChat(texto)} />
    </section>
  )
}
