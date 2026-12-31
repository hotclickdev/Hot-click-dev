import { useTranslation } from 'react-i18next'
import EncargosPanel from '@/features/encargos/EncargosPanel'
import EntradaPagina from './motion/EntradaPagina'
import { EncabezadoPagina } from './ui'

type Props = Readonly<{ volverA: string }>

/**
 * Encargos personalizados — panel compartido PYME / Negocio Plus (misma lógica que admin y emprendedor).
 */
export default function EncargosPage({ volverA }: Props) {
  const { t } = useTranslation()
  return (
    <main className="px-5 pb-10 pt-8 md:max-w-[760px] md:px-16 md:py-12" data-mm="seller-encargos">
      <EntradaPagina>
        <EncabezadoPagina titulo={t('admin.vendedor.encargos.corto')} volverA={volverA} />
        <EncargosPanel
          titulo={t('admin.vendedor.encargos.titulo')}
          subtitulo="Revisá fotos y notas del cliente, cotizá y enviá el link de pago."
        />
      </EntradaPagina>
    </main>
  )
}
