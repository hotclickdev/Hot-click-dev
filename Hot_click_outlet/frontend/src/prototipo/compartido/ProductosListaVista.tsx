import { useMemo, useState, type ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import type { TFunction } from 'i18next'
import EnlaceImportar from '@/features/importarProductos/EnlaceImportar'
import BotonesAgregarProducto from './BotonesAgregarProducto'
import EntradaPagina from './motion/EntradaPagina'
import EstadoVacioConversacional from './motion/EstadoVacioConversacional'
import { ItemListaStagger, ListaStagger } from './motion/ListaStagger'
import ListadoFeedback from './ListadoFeedback'
import { Chip } from './ui'
import FilaProductoLista from './FilaProductoLista'
import {
  filtrosProductos,
  filtrarProductos,
  gruposProductosVisibles,
  bodegasDeProductos,
  filtrarPorBodega,
  type ProductoListaItem,
} from './productosListaHelpers'

export type ProductosListaVariante = 'emp' | 'seller'

type Props = Readonly<{
  productos: ProductoListaItem[]
  cargando: boolean
  error: string | null
  baseNuevo: string
  hrefProducto: (id: string) => string
  encabezado: ReactNode
  variante?: ProductosListaVariante
  mensajeVacio?: string
}>

/**
 * Vista compartida Mis Productos — chrome lo aporta Emp / Seller.
 */
export default function ProductosListaVista({
  productos,
  cargando,
  error,
  baseNuevo,
  hrefProducto,
  encabezado,
  variante = 'seller',
  mensajeVacio,
}: Props) {
  const { t } = useTranslation()
  const [filtro, setFiltro] = useState<string>('Todos')
  const [bodega, setBodega] = useState('')
  const visibles = useMemo(
    () => filtrarPorBodega(filtrarProductos(productos, filtro), bodega),
    [productos, filtro, bodega],
  )
  const bodegas = useMemo(() => bodegasDeProductos(productos), [productos])
  const filtros = useMemo(() => filtrosProductos(productos), [productos])
  const vacio = !cargando && productos.length === 0
  const emp = variante === 'emp'
  const mainClass = emp
    ? 'flex flex-col gap-6 px-5 py-8 md:max-w-[760px] md:gap-6 md:px-16 md:py-12'
    : 'px-5 pb-8 pt-[60px]'

  return (
    <main className={mainClass}>
      <EntradaPagina className={emp ? 'flex flex-col gap-6' : undefined}>
        {encabezado}

        {emp && vacio ? null : <BotonesAgregarProducto baseNuevo={baseNuevo} />}
        <EnlaceImportar to={baseNuevo.replace(/nuevo$/, 'importar')} />

        {emp ? (
          !vacio ? <FilaChipsFiltro filtros={filtros} valor={filtro} onChange={setFiltro} /> : null
        ) : (
          <div className="mt-6 flex gap-2 overflow-x-auto pb-1">
            {filtros.map((item) => (
              <Chip key={item} activo={filtro === item} onClick={() => setFiltro(item)}>
                {etiquetaGrupo(item, t)}
              </Chip>
            ))}
          </div>
        )}

        {bodegas.length > 1 ? (
          <div className={`flex gap-2 overflow-x-auto pb-1 ${emp ? '' : 'mt-2'}`} role="group" aria-label={t('admin.vendedor.catalogo.filtrarBodega')}>
            <Chip activo={bodega === ''} onClick={() => setBodega('')}>{t('admin.vendedor.catalogo.todasBodegas')}</Chip>
            {bodegas.map((b) => (
              <Chip key={b.id} activo={bodega === b.id} onClick={() => setBodega(b.id)}>
                {b.nombre}
              </Chip>
            ))}
          </div>
        ) : null}

        <div data-mm="seller-lista-productos">
          <ListadoFeedback
            cargando={cargando}
            error={error}
            cantidad={productos.length}
            skeletonLabel={t('admin.vendedor.catalogo.cargando')}
            className={emp ? 'space-y-3' : 'mt-6 space-y-3'}
            empty={(
              <EstadoVacioConversacional
                titulo={t('admin.vendedor.catalogo.vacioTitulo')}
                mensaje={mensajeVacio ?? t('admin.vendedor.catalogo.vacioMensaje')}
                accion={emp ? <BotonesAgregarProducto baseNuevo={baseNuevo} /> : undefined}
              />
            )}
          >
            {visibles.length === 0 ? (
              <p className={`text-sm text-hc-muted ${emp ? '' : 'mt-6'}`}>
                {t('admin.vendedor.catalogo.sinResultados')}
              </p>
            ) : emp ? (
              <ListadoGruposEmp productos={visibles} filtro={filtro} hrefProducto={hrefProducto} />
            ) : (
              <ListadoGruposSeller
                productos={visibles}
                filtro={filtro}
                hrefProducto={hrefProducto}
              />
            )}
          </ListadoFeedback>
        </div>
      </EntradaPagina>
    </main>
  )
}

/** Los filtros fijos se comparan por su valor en español; las categorías vienen del catálogo. */
const FILTROS_FIJOS: Record<string, string> = {
  Todos: 'admin.vendedor.catalogo.todos',
  'Recién agregados': 'admin.vendedor.catalogo.recientes',
  Personalizados: 'admin.vendedor.catalogo.personalizados',
}

function etiquetaGrupo(valor: string, t: TFunction): string {
  const clave = FILTROS_FIJOS[valor]
  return clave ? t(clave) : valor
}

function FilaChipsFiltro({
  filtros,
  valor,
  onChange,
}: {
  filtros: string[]
  valor: string
  onChange: (v: string) => void
}) {
  const { t } = useTranslation()
  return (
    <div className="flex gap-2 overflow-x-auto">
      {filtros.map((item) => (
        <Chip key={item} activo={valor === item} onClick={() => onChange(item)}>
          {etiquetaGrupo(item, t)}
        </Chip>
      ))}
    </div>
  )
}

function ListadoGruposEmp({
  productos,
  filtro,
  hrefProducto,
}: {
  productos: ProductoListaItem[]
  filtro: string
  hrefProducto: (id: string) => string
}) {
  const { t } = useTranslation()
  const grupos = gruposProductosVisibles(productos, filtro)
  return (
    <div className="flex flex-col gap-6">
      {grupos.map((grupo) => (
        <section key={grupo.titulo} className="flex flex-col gap-4">
          <h2 className="text-[15px] font-bold">{etiquetaGrupo(grupo.titulo, t)}</h2>
          <ListaStagger className="flex flex-col gap-4">
            {grupo.items.map((producto) => (
              <ItemListaStagger key={producto.id}>
                <FilaProductoLista producto={producto} to={hrefProducto(producto.id)} />
              </ItemListaStagger>
            ))}
          </ListaStagger>
        </section>
      ))}
    </div>
  )
}

function ListadoGruposSeller({
  productos,
  filtro,
  hrefProducto,
}: {
  productos: ProductoListaItem[]
  filtro: string
  hrefProducto: (id: string) => string
}) {
  const { t } = useTranslation()
  const grupos = gruposProductosVisibles(productos, filtro)

  return (
    <div className="mt-6 space-y-5">
      {grupos.map((grupo) =>
        grupo.items.length === 0 ? null : (
          <section key={grupo.titulo}>
            <h2 className="mb-3 text-[15px] font-bold">{etiquetaGrupo(grupo.titulo, t)}</h2>
            <ListaStagger className="space-y-4">
              {grupo.items.map((producto) => (
                <ItemListaStagger key={producto.id}>
                  <FilaProductoLista producto={producto} to={hrefProducto(producto.id)} />
                </ItemListaStagger>
              ))}
            </ListaStagger>
          </section>
        ),
      )}
    </div>
  )
}
