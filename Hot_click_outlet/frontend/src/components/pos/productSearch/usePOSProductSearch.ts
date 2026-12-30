import { useState, useRef, useCallback, useEffect, useLayoutEffect } from 'react'
import { productService } from '@/services/productService'
import api from '@/services/api'
import {
  elegirPorLectura, listaDesdeRespuesta, stockPos,
  type CategoriaPos, type ProductoPos, type ResultadoLectura,
} from './posProductSearchHelpers'

/** Lectura que no agregó nada: el cajero tiene que enterarse aunque ya haya leído otro producto. */
export type AvisoLectura = { tipo: 'ninguno' | 'varios' | 'sinStock' | 'error'; texto: string }

const ESPERA_BUSQUEDA_MS = 200

/** Estado y handlers del buscador POS (texto, categorías y pistola de códigos). */
export function usePOSProductSearch(onAdd: (p: ProductoPos) => void) {
  const [categorias, setCategorias]     = useState<CategoriaPos[]>([])
  const [catSel, setCatSel]             = useState<CategoriaPos | null>(null)
  const [productos, setProductos]       = useState<ProductoPos[]>([])
  const [loadingCat, setLoadingCat]     = useState(false)
  const [loadingProd, setLoadingProd]   = useState(false)
  const [query, setQuery]               = useState('')
  const [searchResults, setSearchResults] = useState<ProductoPos[]>([])
  const [searchLoading, setSearchLoading] = useState(false)
  const [lecturasPendientes, setLecturasPendientes] = useState(0)
  const [avisoLectura, setAvisoLectura] = useState<AvisoLectura | null>(null)
  const inputRef   = useRef<HTMLInputElement>(null)
  const timerRef   = useRef<ReturnType<typeof setTimeout> | undefined>(undefined)
  /** Número de la última búsqueda pedida: una respuesta vieja nunca pisa los resultados del texto actual. */
  const busquedaVigente = useRef(0)
  const colaLecturas = useRef<Promise<void>>(Promise.resolve())
  const seleccionarTexto = useRef(false)
  const montado = useRef(false)
  const onAddRef = useRef(onAdd)

  useEffect(() => { onAddRef.current = onAdd }, [onAdd])

  useEffect(() => {
    montado.current = true
    return () => {
      montado.current = false
      clearTimeout(timerRef.current)
    }
  }, [])

  // El texto que vuelve a la caja queda seleccionado: la próxima lectura lo reemplaza en vez de pegarse.
  useLayoutEffect(() => {
    if (!seleccionarTexto.current) return
    seleccionarTexto.current = false
    inputRef.current?.select()
  }, [query])

  useEffect(() => {
    setLoadingCat(true)
    api.get('/productos/pos/categorias')
      .then(({ data }) => setCategorias(listaDesdeRespuesta<CategoriaPos>(data)))
      .catch((err: unknown) => { console.error('[usePOSProductSearch] categorias', err) })
      .finally(() => setLoadingCat(false))
  }, [])

  /** Vacía la caja y descarta la búsqueda en curso (temporizador y respuesta). */
  const limpiarBusqueda = useCallback(() => {
    clearTimeout(timerRef.current)
    busquedaVigente.current += 1
    setQuery('')
    setSearchResults([])
    setSearchLoading(false)
  }, [])

  const cargarPorCategoria = useCallback((cat: CategoriaPos) => {
    setCatSel(cat)
    limpiarBusqueda()
    setLoadingProd(true)
    api.get(`/productos/pos/categoria/${cat.id}`)
      .then(({ data }) => setProductos(listaDesdeRespuesta<ProductoPos>(data)))
      .catch(() => setProductos([]))
      .finally(() => setLoadingProd(false))
  }, [limpiarBusqueda])

  const cargarTodos = useCallback((cats: CategoriaPos[]) => {
    setCatSel(null)
    limpiarBusqueda()
    if (cats.length === 0) { setProductos([]); return }
    setLoadingProd(true)
    Promise.all(cats.map((cat) => api.get(`/productos/pos/categoria/${cat.id}`)))
      .then((respuestas) => {
        const vistos = new Set<string>()
        const todos: ProductoPos[] = []
        for (const { data } of respuestas) {
          for (const p of listaDesdeRespuesta<ProductoPos>(data)) {
            const id = String(p.id ?? p.idProducto ?? '')
            if (!id || vistos.has(id)) continue
            vistos.add(id)
            todos.push(p)
          }
        }
        setProductos(todos)
      })
      .catch(() => setProductos([]))
      .finally(() => setLoadingProd(false))
  }, [limpiarBusqueda])

  useEffect(() => {
    if (categorias.length === 0) return
    cargarTodos(categorias)
  }, [categorias, cargarTodos])

  const buscar = useCallback((texto: string) => {
    const numero = ++busquedaVigente.current
    const vigente = () => numero === busquedaVigente.current
    const q = texto.trim()
    if (q.length < 2) { setSearchResults([]); setSearchLoading(false); return }
    setSearchLoading(true)
    productService.buscar(q)
      .then((lista) => { if (vigente()) setSearchResults(lista) })
      .catch(() => { if (vigente()) setSearchResults([]) })
      .finally(() => { if (vigente()) setSearchLoading(false) })
  }, [])

  const handleChange = (e: React.ChangeEvent<HTMLInputElement>) => {
    const v = e.target.value
    setQuery(v)
    if (v) setCatSel(null)
    clearTimeout(timerRef.current)
    timerRef.current = setTimeout(() => buscar(v), ESPERA_BUSQUEDA_MS)
  }

  const aplicarLectura = (resultado: ResultadoLectura, texto: string) => {
    if (resultado.tipo === 'agregar') {
      onAddRef.current(resultado.producto)
      setAvisoLectura((previo) => (previo?.texto === texto ? null : previo))
      return
    }
    // Varios parecidos y la caja sigue libre: se muestran para que el cajero toque el correcto.
    if (resultado.tipo === 'varios' && !inputRef.current?.value) {
      busquedaVigente.current += 1
      seleccionarTexto.current = true
      setCatSel(null)
      setQuery(texto)
      setSearchResults(resultado.lista)
      return
    }
    setAvisoLectura({ tipo: resultado.tipo, texto })
  }

  /**
   * Busca exactamente el texto confirmado, nunca los resultados que había en pantalla. Las búsquedas salen en
   * paralelo y se aplican en el orden en que se leyeron.
   */
  const leerTexto = (texto: string) => {
    limpiarBusqueda()
    setLecturasPendientes((n) => n + 1)
    const lectura: Promise<ResultadoLectura> = productService.buscar(texto)
      .then((lista) => elegirPorLectura(lista, texto))
      .catch(() => ({ tipo: 'error' as const }))
    colaLecturas.current = colaLecturas.current
      .then(() => lectura)
      .then((resultado) => { if (montado.current) aplicarLectura(resultado, texto) })
      .catch((err: unknown) => { console.error('[usePOSProductSearch] lectura', err) })
      .finally(() => setLecturasPendientes((n) => n - 1))
  }

  const handleKeyDown = (e: React.KeyboardEvent<HTMLInputElement>) => {
    if (e.key !== 'Enter') return
    e.preventDefault()
    const texto = e.currentTarget.value.trim()
    if (texto) leerTexto(texto)
  }

  /** Toca una tarjeta de la grilla: valida stock y delega en el onAdd del momento (onAddRef), con identidad estable para memo. */
  const handleAdd = useCallback((producto: ProductoPos) => {
    if (stockPos(producto) <= 0) return
    onAddRef.current(producto)
  }, [])

  return {
    categorias,
    catSel,
    productos,
    loadingCat,
    loadingProd,
    query,
    searchResults,
    searchLoading: searchLoading || lecturasPendientes > 0,
    avisoLectura,
    cerrarAvisoLectura: () => setAvisoLectura(null),
    inputRef,
    cargarPorCategoria,
    cargarTodos,
    handleChange,
    handleKeyDown,
    handleAdd,
  }
}
