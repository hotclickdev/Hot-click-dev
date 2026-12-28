import { useEffect, useMemo, useState } from 'react'
import { Navigate, useLocation, useNavigate } from 'react-router-dom'
import { usePuede } from '@/utils/capacidades'
import { rutaVolver } from '@/pages/plataforma/tiendaRapida'
import CabeceraAtras from '../ui/CabeceraAtras'
import { Boton } from '@/prototipo/compartido/ui'
import { RUTA_EMPRENDEDOR } from '../constants'
import {
  mensajeErrorProducto,
  publicarProductoVendedor,
  type ResultadoPublicacion,
} from '@/prototipo/compartido/catalogoVendedorApi'
import { crearClaveAlta } from '@/utils/claveAlta'
import { textoExitoPublicacion } from '@/prototipo/compartido/exitoPublicacionProducto'
import FormularioPorPasos from '@/prototipo/compartido/FormularioPorPasos'
import PasosProductoVendedor from '@/prototipo/compartido/PasosProductoVendedor'
import useFormProductoVendedor from '@/prototipo/compartido/useFormProductoVendedor'
import { tituloFormProducto } from '@/prototipo/compartido/personalizadoProductoHelpers'
import { pasosProducto, validarPasoProducto } from '@/prototipo/compartido/productoVendedorPasos'
import { RequiereBodega } from '@/prototipo/compartido/AvisoSinBodega'
import PantallaExitoWizard, {
  navegarConTransicion,
} from '@/prototipo/compartido/motion/PantallaExitoWizard'

type Props = Readonly<{ personalizado?: boolean }>

const RUTA_NUEVA_BODEGA = `${RUTA_EMPRENDEDOR}/opciones/bodegas/nueva`
const TOTAL_FLUJO_NUEVO = 5
const AUTO_CIERRE_EXITO_MS = 2200

/**
 * Paso agregar producto — catálogo o personalizado según `personalizado` (wizard).
 */
export default function AgregarProductoPage({ personalizado = false }: Props) {
  const navigate = useNavigate()
  const volver = rutaVolver(useLocation().search)
  const form = useFormProductoVendedor(personalizado)
  const pasos = useMemo(() => pasosProducto(personalizado, false), [personalizado])
  const idPaso = pasos[form.paso]?.id
  const [claveAlta] = useState(crearClaveAlta)
  const [exito, setExito] = useState(false)
  const [resultado, setResultado] = useState<ResultadoPublicacion | null>(null)
  const puedeEditar = usePuede('editar')

  if (!puedeEditar) return <Navigate to={`${RUTA_EMPRENDEDOR}/productos`} replace />

  function irAProductos() {
    navegarConTransicion(() => navigate(volver ?? `${RUTA_EMPRENDEDOR}/productos`))
  }

  useEffect(() => {
    if (!exito) return
    const t = window.setTimeout(irAProductos, AUTO_CIERRE_EXITO_MS)
    return () => window.clearTimeout(t)
  }, [exito])

  async function publicar() {
    form.setGuardando(true)
    form.setErrorSubmit(null)
    try {
      setResultado(await publicarProductoVendedor(form.payloadPublicacion(), claveAlta))
      setExito(true)
    } catch (err: unknown) {
      form.setErrorSubmit(mensajeErrorProducto(err, 'No se pudo publicar el producto.'))
    } finally {
      form.setGuardando(false)
    }
  }

  if (exito) {
    const texto = textoExitoPublicacion(resultado)
    return (
      <main className="flex flex-col gap-[22px] px-5 py-8">
        <PantallaExitoWizard
          titulo={texto.titulo}
          mensaje={texto.mensaje}
          accion={<Boton onClick={irAProductos}>Ver productos</Boton>}
        />
      </main>
    )
  }

  return (
    <main className="flex flex-col gap-[22px] px-5 py-8">
      <CabeceraAtras
        titulo={tituloFormProducto(false, personalizado)}
        to={`${RUTA_EMPRENDEDOR}/productos/nuevo`}
      />
      <RequiereBodega to={RUTA_NUEVA_BODEGA}>
      <FormularioPorPasos
        pasos={pasos}
        pasoActual={form.paso}
        onPasoChange={form.setPaso}
        validarPaso={(i) => validarPasoProducto(i, form.datos, false)}
        onFinalizar={publicar}
        etiquetaFinal="Publicar producto"
        enviando={form.guardando}
        progresoOffset={1}
        totalProgreso={TOTAL_FLUJO_NUEVO}
      >
        <PasosProductoVendedor
          idPaso={idPaso}
          personalizado={personalizado}
          editar={false}
          idPrefijo="emp"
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
          onBodegaChange={form.setBodegaId}
          errorSubmit={form.errorSubmit}
        />
      </FormularioPorPasos>
      </RequiereBodega>
    </main>
  )
}
