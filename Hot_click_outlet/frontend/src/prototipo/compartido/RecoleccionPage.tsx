import { useSearchParams } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import RecoleccionPanel from '@/features/recoleccion/RecoleccionPanel'
import EntradaPagina from './motion/EntradaPagina'
import { EncabezadoPagina } from './ui'

type Props = Readonly<{ volverA: string }>

/**
 * «HotClick lo lleva» (antes «Recolección y entrega») para emprendedor, PYME y Negocio Plus. Con `?pedido=ID` el
 * formulario llega con los datos de ese pedido.
 */
export default function RecoleccionPage({ volverA }: Props) {
  const { t } = useTranslation()
  const [params] = useSearchParams()
  return (
    <main className="px-5 pb-10 pt-8 md:max-w-[760px] md:px-16 md:py-12">
      <EntradaPagina className="flex flex-col gap-8">
        <EncabezadoPagina
          titulo={t('entregas.hotclick.titulo')}
          subtitulo={t('entregas.hotclick.subtitulo')}
          volverA={volverA}
        />
        <RecoleccionPanel idPedido={params.get('pedido')} />
      </EntradaPagina>
    </main>
  )
}
