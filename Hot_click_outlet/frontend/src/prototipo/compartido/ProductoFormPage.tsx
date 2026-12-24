import { useCallback, useEffect, useMemo, useState } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import { Boton, EncabezadoPagina } from './ui'
import { useSellerRuta } from './SellerPlanContext'
import { useCatalogoVendedor } from './useCatalogoVendedor'
import {
  guardarProductoVendedor,
  mensajeErrorProducto,
  publicarProductoVendedor,
  type ResultadoPublicacion,
} from './catalogoVendedorApi'
import { textoExitoPublicacion } from './exitoPublicacionProducto'
import FormularioPorPasos from './FormularioPorPasos'
import PasosProductoVendedor from './PasosProductoVendedor'
import useFormProductoVendedor from './useFormProductoVendedor'
import type { ModoPrecioPersonalizado } from './personalizadoProductoHelpers'
import { tituloFormProducto } from './personalizadoProductoHelpers'
import { pasosProducto, validarPasoProducto } from './productoVendedorPasos'
import { RequiereBodega } from './AvisoSinBodega'
import PantallaExitoWizard, { navegarConTransicion } from './motion/PantallaExitoWizard'

import { productoAutocompletarActivo } from '@/config/featureFlags'

type Props = Readonly<{ personalizado?: boolean }>

const TOTAL_FLUJO_NUEVO = 5
const AUTO_CIERRE_EXITO_MS = 2200

/**
 * Alta / edición de producto (PYME / Negocio Plus) — mismo wizard que Emprendedor.
 */
export default function ProductoFormPage({ personalizado = false }: Props) {
  const { id } = useParams()
  const ruta = useSellerRuta()
  const navigate = useNavigate()
  const { seller, cargando } = useCatalogoVendedor()
  const editar = Boolean(id)
  const existente = id ? seller.find((p) => p.id === id) : undefined
  const esPersonalizado = personalizado && !editar
    ? true
    : existente?.esPersonalizado === true
  const form = useFormProductoVendedor(esPersonalizado)
  const { cargarDesde } = form
  const [iniciado, setIniciado] = useState(false)
  const [exito, setExito] = useState(false)
  const [archivoFoto, setArchivoFoto] = useState<File | null>(null)
  const [sugeridos, setSugeridos] = useState({ nombre: false, descripcion: false })
  const [resultado, setResultado] = useState<ResultadoPublicacion | null>(null)
  const pasos = useMemo(() => pasosProducto(esPersonalizado, editar), [esPersonalizado, editar])
  const idPaso = pasos[form.paso]?.id
  const volverA = editar ? ruta('productos') : ruta('productos/nuevo')

  const { setNombre, setDescripcion } = form
  const rellenarIA = useCallback((patch: Partial<Record<'nombre' | 'descripcion', string>>) => {
    if (patch.nombre) setNombre(patch.nombre)
    if (patch.descripcion) setDescripcion(patch.descripcion)
    setSugeridos((s) => ({ nombre: s.nombre || Boolean(patch.nombre), descripcion: s.descripcion || Boolean(patch.descripcion) }))
  }, [setNombre, setDescripcion])
  const autocompletar = productoAutocompletarActivo() && !editar
    ? { archivo: archivoFoto, onArchivoElegido: setArchivoFoto, onRellenar: rellenarIA, sugeridos }
    : undefined

  function irAProductos() {
    navegarConTransicion(() => navigate(ruta('productos')))
  }

  useEffect(() => {
    if (!exito) return
    const t = window.setTimeout(irAProductos, AUTO_CIERRE_EXITO_MS)
    return () => window.clearTimeout(t)
  }, [exito])

  useEffect(() => {
    if (!existente || iniciado) return
    cargarDesde({
      nombre: existente.nombre,
      compra: String(existente.precioCompra),
      venta: String(existente.precio),
      descripcion: existente.descripcion,
      stock: String(existente.stock),
      categoria: existente.categoria,
      categoriaId: existente.categoriaId ?? '',
      estado: existente.estado,
      instrucciones: existente.instruccionesPersonalizacion ?? '',
      modoPrecio: (existente.modoPrecioPersonalizado as ModoPrecioPersonalizado) || 'COTIZACION',
      precioMin: existente.precioPersonalizadoMin != null ? String(existente.precioPersonalizadoMin) : '',
      precioMax: existente.precioPersonalizadoMax != null ? String(existente.precioPersonalizadoMax) : '',
      imagenUrl: existente.imagenUrl ?? '',
    })
    setIniciado(true)
  }, [existente, iniciado, cargarDesde])

  if (editar && cargando && !existente) {
    return (
      <main className="px-5 pb-8 pt-[60px]">
        <EncabezadoPagina titulo={tituloFormProducto(true, false)} volverA={volverA} />
        <p className="text-sm text-hc-muted">Cargando…</p>
      </main>
    )
  }

  if (editar && !cargando && !existente) {
    return (
      <main className="px-5 pb-8 pt-[60px]">
        <EncabezadoPagina titulo={tituloFormProducto(true, false)} volverA={volverA} />
        <p className="text-sm text-hc-muted">No encontramos ese producto.</p>
      </main>
    )
  }

  async function finalizar() {
    form.setGuardando(true)
    form.setErrorSubmit(null)
    try {
      const datos = form.payloadPublicacion()
      if (id) await guardarProductoVendedor(id, datos)
      else setResultado(await publicarProductoVendedor(datos))
      setExito(true)
    } catch (err: unknown) {
      form.setErrorSubmit(mensajeErrorProducto(err, 'No se pudo guardar el producto.'))
    } finally {
      form.setGuardando(false)
    }
  }

  if (exito) {
    const texto = editar ? null : textoExitoPublicacion(resultado)
    return (
      <main className="flex flex-col gap-[22px] px-5 pb-8 pt-[60px]">
        <PantallaExitoWizard
          titulo={texto ? texto.titulo : 'Cambios guardados'}
          mensaje={texto ? texto.mensaje : 'Tu producto quedó actualizado en el catálogo.'}
          accion={<Boton onClick={irAProductos}>Ver productos</Boton>}
        />
      </main>
    )
  }

  return (
    <main className="flex flex-col gap-[22px] px-5 pb-8 pt-[60px]">
      <EncabezadoPagina titulo={tituloFormProducto(editar, esPersonalizado)} volverA={volverA} />
      <RequiereBodega to={ruta('bodegas/nueva')} activo={!editar}>
      <FormularioPorPasos
        pasos={pasos}
        pasoActual={form.paso}
        onPasoChange={form.setPaso}
        validarPaso={(i) => validarPasoProducto(i, form.datos, editar)}
        onFinalizar={finalizar}
        etiquetaFinal={editar ? 'Guardar cambios' : 'Publicar producto'}
        enviando={form.guardando}
        progresoOffset={editar ? 0 : 1}
        totalProgreso={editar ? undefined : TOTAL_FLUJO_NUEVO}
      >
        <PasosProductoVendedor
          idPaso={idPaso}
          personalizado={esPersonalizado}
          editar={editar}
          idPrefijo={editar ? 'pyme-edit' : 'pyme'}
          nombre={form.nombre}
          onNombreChange={(v) => { setSugeridos((s) => ({ ...s, nombre: false })); form.setNombre(v) }}
          compra={form.compra}
          onCompraChange={form.setCompra}
          venta={form.venta}
          onVentaChange={form.setVenta}
          descripcion={form.descripcion}
          onDescripcionChange={(v) => { setSugeridos((s) => ({ ...s, descripcion: false })); form.setDescripcion(v) }}
          stock={form.stock}
          onStockChange={form.setStock}
          categoriaId={form.categoriaId}
          onCategoriaChange={form.elegirCategoria}
          estado={form.estado}
          onEstadoChange={form.setEstado}
          instrucciones={form.instrucciones}
          onInstruccionesChange={form.setInstrucciones}
          modoPrecio={form.modoPrecio}
          onModoChange={form.setModoPrecio}
          precioMin={form.precioMin}
          onPrecioMinChange={form.setPrecioMin}
          precioMax={form.precioMax}
          onPrecioMaxChange={form.setPrecioMax}
          imagenUrl={form.imagenUrl}
          onImagenChange={form.setImagenUrl}
          bodegaId={form.bodegaId}
          onBodegaChange={form.setBodegaId}
          errorSubmit={form.errorSubmit}
          autocompletar={autocompletar}
        />
      </FormularioPorPasos>
      </RequiereBodega>
      {editar && id ? (
        <Boton variante="suave" to={ruta(`productos/${id}/eliminar`)}>Eliminar producto</Boton>
      ) : null}
    </main>
  )
}
