import { useState, useRef, useCallback, useEffect } from 'react'
import { productService } from '@/services/productService'
import { useToast } from '@/components/ui/Toast'
import api from '@/services/api'

import { formatNumber as fmt } from '@/utils/format'

const TODOS = { id: 'TODOS', nombreCategoria: 'Todos' }

function unwrap(data) {
  return Array.isArray(data) ? data : (data?.data ?? [])
}

export default function POSProductSearch({ onAdd }) {
  const { showToast } = useToast()
  const [categorias, setCategorias]     = useState([])
  const [catSel, setCatSel]             = useState(null)   // { id, nombreCategoria }
  const [productos, setProductos]       = useState([])
  const [loadingCat, setLoadingCat]     = useState(false)
  const [loadingProd, setLoadingProd]   = useState(false)
  const [query, setQuery]               = useState('')
  const [searchResults, setSearchResults] = useState([])
  const [searchLoading, setSearchLoading] = useState(false)
  const inputRef   = useRef(null)
  const timerRef   = useRef(null)
  const scanBuffer = useRef('')
  const scanTimer  = useRef(null)
  const categoriaActualRef = useRef(null)

  // Cargar categorías de la empresa
  useEffect(() => {
    setLoadingCat(true)
    api.get('/categorias')
      .then(({ data }) => setCategorias(unwrap(data)))
      .catch(() => showToast('No se pudieron cargar las categorías', 'error'))
      .finally(() => setLoadingCat(false))
  }, [showToast])

  const cargarPorCategoria = useCallback((cat) => {
    setCatSel(cat)
    setQuery('')
    setSearchResults([])
    setLoadingProd(true)
    categoriaActualRef.current = cat.id

    const peticion = cat.id === TODOS.id
      ? productService.adminGetAll(0, 200).then((r) => r.data?.content ?? [])
      : api.get(`/productos/pos/categoria/${cat.id}`).then(({ data }) => unwrap(data))

    peticion
      .then((list) => {
        if (categoriaActualRef.current !== cat.id) return // respuesta de una categoría abandonada
        setProductos(Array.isArray(list) ? list : [])
      })
      .catch(() => {
        if (categoriaActualRef.current !== cat.id) return
        setProductos([])
        showToast('No se pudieron cargar los productos', 'error')
      })
      .finally(() => {
        if (categoriaActualRef.current !== cat.id) return
        setLoadingProd(false)
      })
  }, [showToast])

  // "Todos" cargado por defecto al montar
  useEffect(() => {
    cargarPorCategoria(TODOS)
  }, [cargarPorCategoria])

  const buscar = useCallback((q) => {
    if (!q || q.trim().length < 2) { setSearchResults([]); return }
    setSearchLoading(true)
    productService.buscar(q.trim())
      .then(setSearchResults)
      .catch(() => setSearchResults([]))
      .finally(() => setSearchLoading(false))
  }, [])

  const handleChange = (e) => {
    const v = e.target.value
    setQuery(v)
    clearTimeout(timerRef.current)
    timerRef.current = setTimeout(() => buscar(v), 200)
  }

  const handleKeyDown = (e) => {
    if (e.key === 'Enter') {
      const lista = query ? searchResults : productos
      if (lista.length === 1) handleAdd(lista[0])
      return
    }
    clearTimeout(scanTimer.current)
    scanBuffer.current += e.key.length === 1 ? e.key : ''
    scanTimer.current = setTimeout(() => {
      const code = scanBuffer.current.trim()
      scanBuffer.current = ''
      if (code.length >= 4) buscar(code)
    }, 80)
  }

  const handleAdd = (producto) => {
    const stock = producto.stockActual ?? producto.stock ?? 0
    if (stock <= 0) return
    onAdd(producto)
  }

  return (
    <div className="flex flex-col gap-3">
      {/* Búsqueda */}
      <div className="relative">
        <svg className="absolute left-3 top-1/2 -translate-y-1/2 w-4 h-4" style={{ color: 'var(--hc-text-secondary)' }}
          fill="none" stroke="currentColor" viewBox="0 0 24 24" strokeWidth={2}>
          <path strokeLinecap="round" strokeLinejoin="round" d="M21 21l-4.35-4.35M17 11A6 6 0 1 1 5 11a6 6 0 0 1 12 0z"/>
        </svg>
        <input
          ref={inputRef}
          type="text"
          value={query}
          onChange={handleChange}
          onKeyDown={handleKeyDown}
          placeholder="Buscar o escanear barcode… (F2)"
          className="w-full pl-10 pr-4 py-2.5 rounded-xl text-sm outline-none"
          style={{
            backgroundColor: 'var(--hc-surface)',
            border: `1px solid ${query ? 'var(--hc-link)' : 'var(--hc-border)'}`,
            color: 'var(--hc-text)',
          }}
        />
        {(searchLoading || loadingProd) && (
          <div className="absolute right-3 top-1/2 -translate-y-1/2 w-4 h-4 border-2 rounded-full animate-spin"
            style={{ borderColor: 'var(--hc-link)', borderTopColor: 'transparent' }}/>
        )}
      </div>

      {query ? (
        /* ── Resultados de búsqueda ──────────────────────── */
        searchResults.length === 0 && !searchLoading ? (
          <div className="flex items-center justify-center h-32">
            <p className="text-sm" style={{ color: 'var(--hc-text-secondary)' }}>Sin resultados para "{query}"</p>
          </div>
        ) : (
          <ProductGrid items={searchResults} onAdd={handleAdd} />
        )
      ) : (
        <>
          {/* ── Categorías (fila siempre visible) ─────────── */}
          <div className="flex flex-wrap gap-2.5">
            {loadingCat ? (
              <span className="text-xs" style={{ color: 'var(--hc-text-secondary)' }}>Cargando categorías…</span>
            ) : (
              [TODOS, ...categorias].map((cat) => {
                const activo = catSel?.id === cat.id
                return (
                  <button key={cat.id}
                    onClick={() => cargarPorCategoria(cat)}
                    className="px-5 py-3 rounded-[10px] text-sm transition-colors"
                    style={{
                      border: `1px solid ${activo ? 'var(--hc-link)' : 'var(--hc-border)'}`,
                      backgroundColor: activo ? 'rgba(23,71,168,0.08)' : 'var(--hc-surface)',
                      color: activo ? 'var(--hc-link)' : 'var(--hc-text)',
                      fontWeight: activo ? 700 : 500,
                    }}>
                    {cat.nombreCategoria}
                  </button>
                )
              })
            )}
          </div>

          {/* ── Grid de productos de la categoría/vista actual ── */}
          {loadingProd ? (
            <div className="flex justify-center py-8">
              <div className="w-6 h-6 border-2 rounded-full animate-spin"
                style={{ borderColor: 'var(--hc-link)', borderTopColor: 'transparent' }}/>
            </div>
          ) : (
            <ProductGrid items={productos} onAdd={handleAdd} />
          )}
        </>
      )}
    </div>
  )
}

function ProductGrid({ items, onAdd }) {
  if (!items.length) {
    return (
      <div className="flex flex-col items-center justify-center h-32 gap-2">
        <p className="text-sm" style={{ color: 'var(--hc-text-secondary)' }}>Sin productos en esta categoría</p>
      </div>
    )
  }
  return (
    <div className="grid gap-3.5" style={{ gridTemplateColumns: 'repeat(auto-fill,minmax(160px,1fr))' }}>
      {items.map((p) => {
        const stock     = p.stockActual ?? p.stock ?? 0
        const agotado   = stock <= 0
        const bajo      = stock > 0 && stock <= (p.stockMinimo ?? 5)
        const imagenSrc = p.imagenPrincipalUrl ?? p.imagenUrl ?? null
        let borderColor = 'var(--hc-border)'
        if (agotado) borderColor = 'rgba(208,42,35,0.3)'
        else if (bajo) borderColor = 'rgba(154,103,0,0.3)'
        let stockColor = 'var(--hc-text-secondary)'
        if (agotado) stockColor = 'var(--hc-danger)'
        else if (bajo) stockColor = 'var(--hc-warning)'
        return (
          <button key={p.id ?? p.idProducto}
            onClick={() => agotado || onAdd(p)}
            disabled={agotado}
            className="flex flex-col gap-2.5 rounded-2xl text-left p-3.5 transition-all hover:scale-[1.02] active:scale-[0.97] disabled:opacity-40 disabled:cursor-not-allowed"
            style={{ backgroundColor: 'var(--hc-surface)', border: `1px solid ${borderColor}`, boxShadow: 'var(--hc-shadow-1)' }}>
            <div className="w-full aspect-[4/3] rounded-xl overflow-hidden"
              style={{ background: 'repeating-linear-gradient(45deg,#f3ede4,#f3ede4 6px,#e9e1d4 6px,#e9e1d4 12px)' }}>
              {imagenSrc && (
                <img src={imagenSrc} alt={p.nombreProducto ?? p.nombre} className="w-full h-full object-cover" />
              )}
            </div>
            <div className="flex flex-col gap-0.5">
              <p className="text-sm font-semibold line-clamp-2 leading-tight" style={{ color: 'var(--hc-text)' }}>
                {p.nombreProducto ?? p.nombre}
              </p>
              <p className="text-base font-bold" style={{ color: 'var(--hc-text)', fontFamily: 'var(--hc-font-display)' }}>
                ₡{fmt(p.precioEfectivo ?? p.precioVenta ?? p.precio)}
              </p>
              <p className="text-[11px] font-medium" style={{ color: stockColor }}>
                {agotado ? 'Agotado' : `Stock: ${stock}`}
              </p>
            </div>
          </button>
        )
      })}
    </div>
  )
}
