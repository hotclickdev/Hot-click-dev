import { useId } from 'react'
import { useTranslation } from 'react-i18next'
import { Chip } from '@/prototipo/compartido/ui'
import {
  CLAVES_ESTILO_TIENDA, TEMAS_TIENDA, estiloPerfilTienda, resolverEstiloTienda,
} from './tiendaTheme'

type Props = {
  /** Estilo guardado: `''` = según la categoría. */
  valor: string
  onCambiar: (estilo: string) => void
  nombreNegocio: string
  categoria: string
}

/**
 * Elección del estilo de la tienda con chips y vista previa. Solo cambia las partes de la tienda;
 * los botones y la navegación de HotClick no se tocan.
 */
export default function SelectorEstiloTienda({ valor, onCambiar, nombreNegocio, categoria }: Props) {
  const { t } = useTranslation()
  const idTitulo = useId()
  const tema = TEMAS_TIENDA[resolverEstiloTienda(valor, categoria)]
  const nombre = nombreNegocio.trim() || t('tiendaEstilo.ejemploProducto')

  return (
    <section aria-labelledby={idTitulo} className="mb-4">
      <p id={idTitulo} className="mb-1 text-xs font-medium text-hc-muted">{t('tiendaEstilo.titulo')}</p>
      <p className="mb-2 text-xs text-hc-muted">{t('tiendaEstilo.ayuda')}</p>
      <div role="group" aria-labelledby={idTitulo} className="mb-3 flex flex-wrap gap-2">
        <Chip activo={valor === ''} onClick={() => onCambiar('')}>{t('tiendaEstilo.automatico')}</Chip>
        {CLAVES_ESTILO_TIENDA.map((clave) => (
          <Chip key={clave} activo={valor === clave} onClick={() => onCambiar(clave)}>{t(`tiendaEstilo.${clave}`)}</Chip>
        ))}
      </div>
      <p className="mb-1 text-xs font-medium text-hc-muted">{t('tiendaEstilo.vistaPrevia')}</p>
      <div
        data-testid="vista-previa-estilo"
        data-estilo-tienda={tema.clave}
        className="hc-estilo-tienda flex flex-col gap-3 rounded-xl p-4"
        style={estiloPerfilTienda(tema)}
      >
        <p
          className="font-display text-[18px] font-bold leading-6"
          style={{ textTransform: tema.mayusculas ? 'uppercase' : 'none', letterSpacing: tema.espaciado }}
        >
          {nombre}
        </p>
        <p className="text-[13px]" style={{ color: tema.sub }}>{t('tiendaEstilo.vistaPreviaTexto')}</p>
        <article className="flex flex-col gap-1 border p-3" style={{ backgroundColor: tema.card, borderColor: tema.borde }}>
          <p className="text-[13px] font-medium">{t('tiendaEstilo.ejemploProducto')}</p>
          <p className="text-[12px]" style={{ color: tema.sub }}>{t('tiendaEstilo.ejemploDetalle')}</p>
        </article>
      </div>
    </section>
  )
}
