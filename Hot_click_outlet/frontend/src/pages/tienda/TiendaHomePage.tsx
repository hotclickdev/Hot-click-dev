import { useState, useEffect, useCallback, type FormEvent } from 'react'
import { useParams } from 'react-router-dom'
import tiendaService from '@/services/tiendaService'
import useTiendaStore from '@/store/tiendaStore'
import TiendaHistorias from './TiendaHistorias'
import TiendaHomeVista, { type CategoriaTienda } from './TiendaHomeVista'
import { fichaV2Activa, temasTiendaActivo } from '@/config/featureFlags'
import { aparienciaPublica } from '@/services/aparienciaTienda'
import { VerPedidoEscritorio } from './TiendaBarraPedido'
import { descripcionVisible } from '@/pages/admin/mi-empresa/miEmpresaHelpers'
import type { Producto } from '@/types/producto'
import type { Id } from '@/types/api'

/** Perfil del negocio en /tienda/:slug: carga el catálogo y pinta `TiendaHomeVista`, el único diseño de tienda. */
export default function TiendaHomePage() {
  const { slug } = useParams()
  const { agregarAlCarrito, empresa, totalItems, totalImporte } = useTiendaStore()
  const [productos, setProductos] = useState<Producto[]>([])
  const [categorias, setCategorias] = useState<CategoriaTienda[]>([])
  const [loading, setLoading] = useState(true)
  const [loadError, setLoadError] = useState(false)
  const [page, setPage] = useState(0)
  const [totalPages, setTotalPages] = useState(1)
  const [totalProductos, setTotalProductos] = useState(0)
  const [busqueda, setBusqueda] = useState('')
  const [query, setQuery] = useState('')
  const [catActiva, setCatActiva] = useState<Id | null>(null)
  const [agregados, setAgregados] = useState<Record<string, boolean>>({})

  const cargarProductos = useCallback((p = 0, q = query, catId: Id | null = catActiva) => {
    setLoading(true)
    setLoadError(false)
    tiendaService.getProductos(slug as string, { page: p, size: 20, q: q || undefined, categoriaId: catId || undefined })
      .then((res) => {
        setProductos(res.content ?? [])
        setTotalPages(res.totalPages ?? 1)
        setTotalProductos((res as { totalElements?: number }).totalElements ?? res.content?.length ?? 0)
        setPage(p)
      })
      .catch((err: unknown) => {
        console.error('[TiendaHomePage] productos', err)
        setLoadError(true)
        setProductos([])
      })
      .finally(() => setLoading(false))
  }, [slug, query, catActiva]) // eslint-disable-line react-hooks/exhaustive-deps

  useEffect(() => {
    tiendaService.getCategorias(slug as string).then((data: unknown) => setCategorias(data as CategoriaTienda[])).catch((err: unknown) => {
      console.error('[TiendaHomePage] categorias', err)
    })
    cargarProductos(0, '', null)
  }, [slug]) // eslint-disable-line react-hooks/exhaustive-deps

  const hayFiltro = Boolean(query || catActiva)
  const catalogoNuevo = !loading && !loadError && productos.length === 0 && !hayFiltro
  const busquedaVacia = !loading && !loadError && productos.length === 0 && hayFiltro
  const nombre = (empresa?.nombreComercial ?? slug) as string
  const sobreNosotros = descripcionVisible(empresa?.descripcion ?? '')

  const buscar = (e: FormEvent) => {
    e.preventDefault()
    setQuery(busqueda)
    setCatActiva(null)
    cargarProductos(0, busqueda, null)
  }

  const filtrarCategoria = (catId: Id | null) => {
    const nueva = catId === catActiva ? null : catId
    setCatActiva(nueva)
    setQuery('')
    setBusqueda('')
    cargarProductos(0, '', nueva)
  }

  const limpiarFiltros = () => {
    setQuery('')
    setBusqueda('')
    setCatActiva(null)
    cargarProductos(0, '', null)
  }

  const handleAgregar = (producto: Producto) => {
    agregarAlCarrito(producto, 1)
    setAgregados((prev) => ({ ...prev, [String(producto.id)]: true }))
    setTimeout(() => setAgregados((prev) => ({ ...prev, [String(producto.id)]: false })), 1200)
  }

  const v2 = fichaV2Activa()
  // Fondo con imagen elegido por el negocio (VITE_FF_TEMAS_TIENDA). Apagado o sin imagen, la tienda es la de siempre.
  const apariencia = temasTiendaActivo() ? aparienciaPublica(empresa) : null

  return (
    <TiendaHomeVista
      slug={slug as string}
      empresa={empresa}
      nombre={nombre}
      sobreNosotros={sobreNosotros}
      v2={v2}
      coloresMarca={temasTiendaActivo()}
      apariencia={apariencia}
      productos={productos}
      categorias={categorias}
      loading={loading}
      loadError={loadError}
      catalogoNuevo={catalogoNuevo}
      busquedaVacia={busquedaVacia}
      totalProductos={totalProductos}
      page={page}
      totalPages={totalPages}
      busqueda={busqueda}
      catActiva={catActiva}
      agregados={agregados}
      historias={v2 ? <TiendaHistorias slug={slug as string} /> : null}
      verPedido={<VerPedidoEscritorio slug={slug as string} cantidad={totalItems()} total={totalImporte()} />}
      onBusqueda={setBusqueda}
      onBuscar={buscar}
      onFiltrar={filtrarCategoria}
      onCargar={cargarProductos}
      onAgregar={handleAgregar}
      onLimpiar={limpiarFiltros}
      onReintentar={() => cargarProductos(page, query, catActiva)}
    />
  )
}
