import { useEffect, useMemo, useRef, useState } from 'react'
import { Navigate, useNavigate, useParams } from 'react-router-dom'
import { usePuede } from '@/utils/capacidades'
import { Boton, EncabezadoPagina } from './ui'
import { useSellerRuta } from './SellerPlanContext'
import { useCatalogoVendedor } from './useCatalogoVendedor'
import {
  guardarProductoVendedor,
  mensajeErrorProducto,
  publicarProductoVendedor,
  type ResultadoPublicacion,
} from './catalogoVendedorApi'
import { crearClaveAlta } from '@/utils/claveAlta'
import { textoExitoPublicacion } from './exitoPublicacionProducto'
import FormularioPorPasos from './FormularioPorPasos'
import PasosProductoVendedor from './PasosProductoVendedor'
import useFormProductoVendedor from './useFormProductoVendedor'
import type { ModoPrecioPersonalizado } from './personalizadoProductoHelpers'
import { tituloFormProducto } from './personalizadoProductoHelpers'
import { pasosProducto, validarPasoProducto } from './productoVendedorPasos'
import { RequiereBodega } from './AvisoSinBodega'
import PantallaExitoWizard, { navegarConTransicion } from './motion/PantallaExitoWizard'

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
  /** Stock con que se abrió el formulario (base del ajuste relativo): no cambia si la lista se refresca. */
  const stockCargado = useRef<number | null>(null)
  const [claveAlta] = useState(crearClaveAlta)
  const [exito, setExito] = useState(false)
  const [resultado, setResultado] = useState<ResultadoPublicacion | null>(null)
  const pasos = useMemo(() => pasosProducto(esPersonalizado, editar), [esPersonalizado, editar])
  const idPaso = pasos[form.paso]?.id
  const volverA = editar ? ruta('productos') : ruta('productos/nuevo')
  const puedeEditar = usePuede('editar')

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
      // Sin existencias visibles el formulario lleva un valor neutro: el servidor conserva el real.
      stock: existente.ocultaExistencias ? '1' : String(existente.stock),
      bodegaId: existente.bodegaId,
      categoria: existente.categoria,
      categoriaId: existente.categoriaId ?? '',
      estado: existente.estado,
      instrucciones: existente.instruccionesPersonalizacion ?? '',
      modoPrecio: (existente.modoPrecioPersonalizado as ModoPrecioPersonalizado) || 'COTIZACION',
      precioMin: existente.precioPersonalizadoMin != null ? String(existente.precioPersonalizadoMin) : '',
      precioMax: existente.precioPersonalizadoMax != null ? String(existente.precioPersonalizadoMax) : '',
      imagenUrl: existente.imagenUrl ?? '',
    })
    stockCargado.current = existente.ocultaExistencias ? null : existente.stock
    setIniciado(true)
  }, [existente, iniciado, cargarDesde])

  // El wizard no tiene modo lectura: sin permiso no entra (ni a crear ni a editar).
  if (!puedeEditar) return <Navigate to={ruta('productos')} replace />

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
      // La bodega solo viaja si la cambiaron: guardar otra cosa no la toca.
      if (id && datos.bodegaId === existente?.bodegaId) delete datos.bodegaId
      if (id) await guardarProductoVendedor(id, datos, stockCargado.current)
      else setResultado(await publicarProductoVendedor(datos, claveAlta))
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
          onNombreChange={form.setNombre}
          compra={form.compra}
          onCompraChange={form.setCompra}
          venta={form.venta}
          onVentaChange={form.setVenta}
          descripcion={form.descripcion}
          onDescripcionChange={form.setDescripcion}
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
          onBodegaChange={existente?.ocultaBodega ? undefined : form.setBodegaId}
          ocultaCostos={existente?.ocultaCostos}
          ocultaExistencias={existente?.ocultaExistencias}
          errorSubmit={form.errorSubmit}
        />
      </FormularioPorPasos>
      </RequiereBodega>
      {editar && id ? (
        <Boton variante="suave" to={ruta(`productos/${id}/eliminar`)}>Eliminar producto</Boton>
      ) : null}
    </main>
  )
}
