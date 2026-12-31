import { useEffect, useMemo, useRef, useState } from 'react'
import { Navigate, useNavigate, useParams } from 'react-router-dom'
import { usePuede } from '@/utils/capacidades'
import { Boton } from '@/prototipo/compartido/ui'
import CabeceraAtras from '../ui/CabeceraAtras'
import { RUTA_EMPRENDEDOR } from '../constants'
import { useCatalogoEmprendedor } from '../hooks/useCatalogoEmprendedor'
import { MENSAJE_404, TITULO_404, estadoEditor } from './editarProductoEstado'
import { guardarProductoVendedor, mensajeErrorProducto } from '@/prototipo/compartido/catalogoVendedorApi'
import FormularioPorPasos from '@/prototipo/compartido/FormularioPorPasos'
import PasosProductoVendedor from '@/prototipo/compartido/PasosProductoVendedor'
import useFormProductoVendedor from '@/prototipo/compartido/useFormProductoVendedor'
import type { ModoPrecioPersonalizado } from '@/prototipo/compartido/personalizadoProductoHelpers'
import { pasosProducto, validarPasoProducto } from '@/prototipo/compartido/productoVendedorPasos'
import PantallaExitoWizard, {
  navegarConTransicion,
} from '@/prototipo/compartido/motion/PantallaExitoWizard'

const AUTO_CIERRE_EXITO_MS = 2200

/**
 * Editar producto — catálogo o personalizado según el producto cargado (wizard).
 */
export default function EditarProductoPage() {
  const { id = '' } = useParams()
  const navigate = useNavigate()
  const { productos, cargando, error } = useCatalogoEmprendedor()
  const original = useMemo(() => productos.find((p) => p.id === id), [productos, id])
  const esPersonalizado = original?.esPersonalizado === true
  const form = useFormProductoVendedor(esPersonalizado)
  const { cargarDesde } = form
  const [iniciado, setIniciado] = useState(false)
  /** Stock con que se abrió el formulario (base del ajuste relativo): no cambia si la lista se refresca. */
  const stockCargado = useRef<number | null>(null)
  const [exito, setExito] = useState(false)
  const pasos = useMemo(() => pasosProducto(esPersonalizado, true), [esPersonalizado])
  const idPaso = pasos[form.paso]?.id

  function irAProductos() {
    navegarConTransicion(() => navigate(`${RUTA_EMPRENDEDOR}/productos`))
  }

  useEffect(() => {
    if (!exito) return
    const t = window.setTimeout(irAProductos, AUTO_CIERRE_EXITO_MS)
    return () => window.clearTimeout(t)
  }, [exito])

  useEffect(() => {
    if (!original || iniciado) return
    cargarDesde({
      nombre: original.nombre,
      compra: String(original.precioCompra),
      venta: String(original.precio),
      descripcion: original.descripcion,
      stock: original.ocultaExistencias ? '1' : String(original.stock),
      bodegaId: original.bodegaId,
      categoria: original.categoria,
      categoriaId: original.categoriaId ?? '',
      estado: original.estado,
      instrucciones: original.instruccionesPersonalizacion ?? '',
      modoPrecio: (original.modoPrecioPersonalizado as ModoPrecioPersonalizado) || 'COTIZACION',
      precioMin: original.precioPersonalizadoMin != null ? String(original.precioPersonalizadoMin) : '',
      precioMax: original.precioPersonalizadoMax != null ? String(original.precioPersonalizadoMax) : '',
      imagenUrl: original.imagenUrl ?? '',
    })
    stockCargado.current = original.ocultaExistencias ? null : original.stock
    setIniciado(true)
  }, [original, iniciado, cargarDesde])

  // El wizard no tiene modo lectura: sin permiso de edición no entra.
  const puedeEditar = usePuede('editar')
  if (!puedeEditar) return <Navigate to={`${RUTA_EMPRENDEDOR}/productos`} replace />

  const estado = estadoEditor(cargando, error, Boolean(original))

  if (estado === 'cargando') {
    return (
      <main className="px-5 py-8">
        <CabeceraAtras titulo="Editar Producto" to={`${RUTA_EMPRENDEDOR}/productos`} />
        <p className="mt-6 text-sm text-hc-muted">Cargando producto…</p>
      </main>
    )
  }

  if (estado === 'error' || !original) {
    return (
      <main className="px-5 py-8">
        <CabeceraAtras titulo="Editar Producto" to={`${RUTA_EMPRENDEDOR}/productos`} />
        {estado === 'error' ? (
          <p role="alert" className="mt-6 text-sm text-hc-muted">{error}</p>
        ) : (
          <section role="alert" className="mt-6 flex flex-col gap-2">
            <h2 className="text-base font-bold">{TITULO_404}</h2>
            <p className="text-sm text-hc-muted">{MENSAJE_404}</p>
          </section>
        )}
        <div className="mt-4">
          <Boton variante="suave" to={`${RUTA_EMPRENDEDOR}/productos`}>Volver a mis productos</Boton>
        </div>
      </main>
    )
  }

  async function guardar() {
    form.setGuardando(true)
    form.setErrorSubmit(null)
    try {
      const datos = form.payloadPublicacion()
      // La bodega solo viaja si la cambiaron: guardar otra cosa no la toca.
      if (datos.bodegaId === original?.bodegaId) delete datos.bodegaId
      await guardarProductoVendedor(id, datos, stockCargado.current)
      setExito(true)
    } catch (err: unknown) {
      form.setErrorSubmit(mensajeErrorProducto(err, 'No se pudo guardar el producto.'))
    } finally {
      form.setGuardando(false)
    }
  }

  if (exito) {
    return (
      <main className="flex flex-col gap-[22px] px-5 py-8">
        <PantallaExitoWizard
          titulo="Cambios guardados"
          mensaje="Tu producto quedó actualizado en el catálogo."
          accion={<Boton onClick={irAProductos}>Ver productos</Boton>}
        />
      </main>
    )
  }

  return (
    <main className="flex flex-col gap-[22px] px-5 py-8">
      <CabeceraAtras
        titulo={esPersonalizado ? 'Editar personalizado' : 'Editar Producto'}
        to={`${RUTA_EMPRENDEDOR}/productos`}
      />
      <FormularioPorPasos
        pasos={pasos}
        pasoActual={form.paso}
        onPasoChange={form.setPaso}
        validarPaso={(i) => validarPasoProducto(i, form.datos, true)}
        onFinalizar={guardar}
        etiquetaFinal="Guardar cambios"
        enviando={form.guardando}
      >
        <PasosProductoVendedor
          idPaso={idPaso}
          personalizado={esPersonalizado}
          editar
          idPrefijo="emp-edit"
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
          onBodegaChange={original.ocultaBodega ? undefined : form.setBodegaId}
          ocultaCostos={original.ocultaCostos}
          ocultaExistencias={original.ocultaExistencias}
          errorSubmit={form.errorSubmit}
        />
      </FormularioPorPasos>
      <Boton variante="suave" to={`${RUTA_EMPRENDEDOR}/productos/${id}/eliminar`}>
        Eliminar producto
      </Boton>
    </main>
  )
}
