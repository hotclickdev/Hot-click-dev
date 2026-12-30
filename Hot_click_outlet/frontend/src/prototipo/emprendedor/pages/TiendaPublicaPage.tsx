import { useMemo, useState } from 'react'
import { Link } from 'react-router-dom'
import { formatoColon } from '@/theme/formatoColon'
import EntradaPagina from '@/prototipo/compartido/motion/EntradaPagina'
import EstadoVacioConversacional from '@/prototipo/compartido/motion/EstadoVacioConversacional'
import { ItemListaStagger, ListaStagger } from '@/prototipo/compartido/motion/ListaStagger'
import iconOjo from '../assets/icon-ojo.svg'
import iconBuscar from '../assets/icon-buscar.svg'
import BadgeEstado from '../ui/BadgeEstado'
import FilaChips from '../ui/FilaChips'
import Miniatura from '../ui/Miniatura'
import { RUTA_EMPRENDEDOR } from '../constants'
import { useCatalogoEmprendedor } from '../hooks/useCatalogoEmprendedor'
import VitrinaEditable from '@/prototipo/compartido/VitrinaEditable'
import type { ProductoEmprendedor } from '../types'
import { TODOS, categoriasPublicadas, filtrarProductos } from './tiendaPublicaVista'

/**
 * Paso 5 Tienda vista pública (Figma 15:2).
 */
export default function TiendaPublicaPage() {
  const { productos, cargando, error } = useCatalogoEmprendedor()
  const [filtro, setFiltro] = useState<string>(TODOS)
  const [busqueda, setBusqueda] = useState('')
  const publicados = useMemo(
    () => productos.filter((p) => p.estado === 'Publicado'),
    [productos],
  )
  const categorias = useMemo(() => categoriasPublicadas(publicados), [publicados])
  // Si la categoría elegida desaparece (producto pausado o borrado), volvemos a «Todos».
  const filtroEfectivo = categorias.includes(filtro) ? filtro : TODOS
  const opciones = useMemo(() => [TODOS, ...categorias], [categorias])
  const visibles = useMemo(
    () => filtrarProductos(publicados, { categoria: filtroEfectivo, busqueda }),
    [publicados, filtroEfectivo, busqueda],
  )

  return (
    <main>
      <div className="flex items-center justify-center gap-1.5 bg-[var(--hc-n-900)] py-2">
        <span className="h-3.5 w-[18px] overflow-hidden">
          <img src={iconOjo} alt="" width={18} height={14} className="size-full" />
        </span>
        <p className="text-[12px] font-medium text-white">Así te ven los compradores</p>
      </div>
      <EntradaPagina>
        <VitrinaEditable />
        <div className="flex flex-col gap-[18px] px-5 pb-10 pt-2">
          <div className="flex items-center gap-2 rounded-xl bg-hc-surface-2 px-3.5">
            <span className="size-3.5 shrink-0 overflow-hidden">
              <img src={iconBuscar} alt="" width={14} height={14} className="size-full" />
            </span>
            <input
              type="search"
              aria-label="Buscar en esta tienda"
              placeholder="Buscar en esta tienda"
              value={busqueda}
              onChange={(evento) => setBusqueda(evento.target.value)}
              className="min-h-11 w-full bg-transparent text-[16px] text-hc-text outline-none placeholder:text-hc-muted"
            />
          </div>
          {categorias.length >= 2 ? (
            <FilaChips valor={filtroEfectivo} opciones={opciones} onChange={setFiltro} />
          ) : null}
          <h2 className="text-[15px] font-bold">Productos de esta tienda</h2>
          {cargando ? <p className="text-sm text-hc-muted">Cargando productos…</p> : null}
          {error ? (
            <p role="alert" className="text-sm text-hc-danger">
              {error}
            </p>
          ) : null}
          {!cargando && !error && publicados.length === 0 ? (
            <EstadoVacioConversacional
              titulo="Tu vitrina está vacía"
              mensaje="Todavía no tenés productos publicados. Agregá uno desde Mis Productos."
              accion={
                <Link
                  to={`${RUTA_EMPRENDEDOR}/productos`}
                  className="inline-flex min-h-11 items-center rounded-full bg-hc-primary-boton hover:bg-hc-primary-boton-hover active:bg-hc-primary-boton-press px-5 text-sm font-semibold text-white"
                >
                  Ir a Mis Productos
                </Link>
              }
            />
          ) : null}
          {!cargando && !error && publicados.length > 0 && visibles.length === 0 ? (
            <EstadoVacioConversacional
              titulo="Sin productos en este filtro"
              mensaje="Probá con otra categoría o volvé a Todos."
            />
          ) : null}
          {!cargando && visibles.length > 0 ? (
            <ListaStagger className="grid grid-cols-2 gap-3">
              {visibles.map((producto) => (
                <ItemListaStagger key={producto.id}>
                  <TarjetaTienda producto={producto} />
                </ItemListaStagger>
              ))}
            </ListaStagger>
          ) : null}
        </div>
      </EntradaPagina>
    </main>
  )
}

function TarjetaTienda({ producto }: { producto: ProductoEmprendedor }) {
  return (
    <Link to={`${RUTA_EMPRENDEDOR}/tienda/${producto.id}`} className="flex flex-col gap-2">
      <Miniatura src={producto.imagenUrl} alt="" size="lg" />
      <BadgeEstado>Disponible</BadgeEstado>
      <p className="text-xs font-medium">{producto.nombre}</p>
      <p className="text-[13px] font-bold text-hc-primary-text">{formatoColon(producto.precio)}</p>
    </Link>
  )
}
