import type { ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router-dom'
import IconoFigma from '@/components/comprador/IconoFigma'
import { ICONOS_COMPRADOR } from '@/components/comprador/iconosComprador'
import useWishlistStore from '@/store/wishlistStore'
import { esProductoCotizable, textoPrecioProducto } from '@/utils/precioProducto'
import { CLASE_ACCION_SECUNDARIA } from '@/pages/tienda/TiendaEncabezadoNegocio'
import { ICONOS_TIENDA } from '@/pages/tienda/iconosTienda'
import TiendaComoComprarle from '@/pages/tienda/TiendaComoComprarle'
import { contactoVisible, mesAnioCorto, ubicacionCorta, urlInstagram } from '@/pages/tienda/tiendaHelpers'
import { useCompartirTienda } from '@/pages/tienda/useCompartirTienda'
import type { AparienciaTienda } from '@/services/aparienciaTienda'
import type { EmpresaTiendaPublica } from '@/types/tienda'
import type { Producto } from '@/types/producto'
import { MarcoTema, PortadaTema, RejillaTema, TarjetaTema } from './PiezasTema'
import type { TemaPerfil } from './temas'

type Props = {
  tema: TemaPerfil
  apariencia: AparienciaTienda
  empresa: EmpresaTiendaPublica | null
  slug: string
  nombre: string
  sobreNosotros: string
  tituloCatalogo: ReactNode
  productos: readonly Producto[]
  agregados: Readonly<Record<string, boolean>>
  onAgregar: (producto: Producto) => void
  historias?: ReactNode
  verPedido?: ReactNode
  buscador?: ReactNode
  filtros?: ReactNode
  /** Carga, error o catálogo vacío. */
  estado?: ReactNode
  paginacion?: ReactNode
}

/** Perfil de la tienda con el tema elegido por el negocio. Los datos y las acciones son los de `TiendaHomePage`. */
export default function PerfilConTema(props: Props) {
  const { tema, apariencia, empresa, slug, nombre, sobreNosotros, productos, agregados, onAgregar } = props
  const { t } = useTranslation()
  return (
    <MarcoTema tema={tema} apariencia={apariencia}>
      <PortadaTema
        tema={tema}
        nombre={nombre}
        tagline={empresa?.tagline}
        logoUrl={empresa?.logoUrl}
        portadaUrl={empresa?.ogImagenUrl}
        datos={useDatosNegocio(empresa)}
        acciones={<AccionesNegocio empresa={empresa} nombre={nombre} />}
        comoTitulo
      />
      {props.historias}
      <div className="tt-contenido">
        <section className="flex flex-col gap-4">
          <div className="flex flex-wrap items-center justify-between gap-3 max-lg:[&>form]:w-full">
            <h2 className="tt-seccion">{props.tituloCatalogo}</h2>
            {props.verPedido}
            {props.buscador}
          </div>
          {props.filtros}
          {props.estado}
          {productos.length > 0 && (
            <RejillaTema tema={tema}>
              {productos.map((p) => (
                <ProductoConTema key={p.id} tema={tema} slug={slug} producto={p} agregado={!!agregados[String(p.id)]} onAgregar={onAgregar} />
              ))}
            </RejillaTema>
          )}
          {props.paginacion}
        </section>
        <div className="tt-info" data-dos={sobreNosotros ? '' : undefined}>
          {sobreNosotros && (
            <section className="flex flex-col gap-3">
              <h2 className="tt-seccion">{t('tienda.sobreNosotros')}</h2>
              <p>{sobreNosotros}</p>
            </section>
          )}
          <section className="flex flex-col gap-3">
            <h2 className="tt-seccion">{t('tienda.comoComprarle')}</h2>
            <TiendaComoComprarle empresa={empresa} />
          </section>
        </div>
      </div>
    </MarcoTema>
  )
}

function useDatosNegocio(empresa: EmpresaTiendaPublica | null): string[] {
  const { t } = useTranslation()
  const desde = mesAnioCorto(empresa?.enHotclickDesde)
  return [
    empresa?.categoriaNegocio ?? '',
    ubicacionCorta(empresa?.retiro),
    desde ? t('tienda.enHotclickDesde', { fecha: desde }) : '',
    empresa?.zonaEnvio ? t('tienda.enviosA', { zona: empresa.zonaEnvio }) : '',
    empresa?.facturaElectronica ? t('tienda.factura') : '',
  ].filter((v, i, lista) => v !== '' && lista.indexOf(v) === i)
}

/** Mismas acciones y misma regla de contacto que `TiendaEncabezadoNegocio`. */
function AccionesNegocio({ empresa, nombre }: { empresa: EmpresaTiendaPublica | null; nombre: string }) {
  const { t } = useTranslation()
  const compartir = useCompartirTienda(nombre)
  const { whatsapp, instagram } = contactoVisible(empresa)
  return (
    <>
      {whatsapp && (
        <a href={`https://wa.me/${whatsapp}?text=${encodeURIComponent(t('tienda.waTexto', { nombre }))}`} target="_blank" rel="noopener noreferrer" className={CLASE_ACCION_SECUNDARIA}>
          <IconoFigma src={ICONOS_TIENDA.accionWhatsapp} size={16} />
          WhatsApp
        </a>
      )}
      {instagram && (
        <a href={urlInstagram(instagram)} target="_blank" rel="noopener noreferrer" className={CLASE_ACCION_SECUNDARIA}>
          <IconoFigma src={ICONOS_TIENDA.accionInstagram} size={16} />
          Instagram
        </a>
      )}
      <button type="button" onClick={compartir} className={CLASE_ACCION_SECUNDARIA}>
        <IconoFigma src={ICONOS_TIENDA.accionCompartir} size={16} />
        {t('tienda.compartir')}
      </button>
    </>
  )
}

function ProductoConTema({ tema, slug, producto, agregado, onAgregar }: {
  tema: TemaPerfil
  slug: string
  producto: Producto
  agregado: boolean
  onAgregar: (producto: Producto) => void
}) {
  const { t } = useTranslation()
  const alternarFavorito = useWishlistStore((s) => s.toggle)
  const esFavorito = useWishlistStore((s) => s.items.some((i) => i.id === producto.id))
  const destino = `/tienda/${slug}/producto/${producto.id}`
  const nombre = producto.nombre ?? ''
  return (
    <TarjetaTema
      tema={tema}
      nombre={nombre}
      precio={textoPrecioProducto(producto)}
      imagenUrl={producto.imagenUrl}
      destino={destino}
      favorito={(
        <button
          type="button"
          className="tt-favorito"
          onClick={() => alternarFavorito(producto)}
          aria-pressed={esFavorito}
          aria-label={t('aparienciaTienda.favorito', { nombre })}
        >
          <IconoFigma src={ICONOS_COMPRADOR.favorito} size={16} />
        </button>
      )}
      accion={esProductoCotizable(producto) ? (
        <Link to={destino} className="tt-agregar" aria-label={t('aparienciaTienda.personalizar', { nombre })}>
          <IconoFigma src={ICONOS_COMPRADOR.agregar} size={16} />
        </Link>
      ) : (
        <button
          type="button"
          className="tt-agregar"
          data-volar=""
          data-listo={agregado ? '' : undefined}
          onClick={() => onAgregar(producto)}
          aria-label={t(agregado ? 'aparienciaTienda.agregado' : 'aparienciaTienda.agregar', { nombre })}
        >
          <IconoFigma src={agregado ? ICONOS_COMPRADOR.agregadoCheck : ICONOS_COMPRADOR.agregar} size={16} />
        </button>
      )}
    />
  )
}
