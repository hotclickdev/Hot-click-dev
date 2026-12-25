import { useCallback, useRef, useState, type FormEvent } from 'react'
import { useNavigate } from 'react-router-dom'
import { crearClaveAlta } from '@/utils/claveAlta'
import { productService, denormalizeProduct } from '@/services/productService'
import { ofertaService } from '@/services/ofertaService'
import {
  PCT_OFERTA_RAPIDA,
  idDesdeRespuestaProducto,
  stockBaseParaGuardar,
  type StockBaseGuardado,
  mensajeErrorProducto,
  accionErrorProducto,
} from './productosHelpers'
import type { AdminProductsActionsDeps, ProductoAdmin } from './productosHelpers'

export function useAdminProductsCrud(deps: Pick<AdminProductsActionsDeps,
  | 'bodegas'
  | 'form'
  | 'editing'
  | 'deleteTarget'
  | 'editInitialFormRef'
  | 'toast'
  | 'setProducts'
  | 'setModalOpen'
  | 'setSaving'
  | 'setDeleteTarget'
> & { load: (page?: number) => void | Promise<void> }) {
  const {
    bodegas,
    form,
    editing,
    deleteTarget,
    editInitialFormRef,
    toast,
    load,
    setProducts,
    setModalOpen,
    setSaving,
    setDeleteTarget,
  } = deps
  const navigate = useNavigate()
  /** Tras un update exitoso el stock del formulario pasa a ser la base: un segundo guardado no reaplica el delta. */
  const stockGuardadoRef = useRef<StockBaseGuardado<ProductoAdmin>>(null)
  const [claveAlta] = useState(crearClaveAlta)
  /** El botón se deshabilita recién en el siguiente render: esto corta el segundo clic del mismo instante. */
  const enviandoRef = useRef(false)

  const handleSave = useCallback(async (e: FormEvent) => {
    e.preventDefault()
    if (enviandoRef.current) return
    if (!form.categoriaId) {
      toast({ message: 'Selecciona una categoría', type: 'error' })
      return
    }
    if (!form.bodegaId && bodegas.length > 0) {
      toast({ message: 'Selecciona una bodega', type: 'error' })
      return
    }
    const compra = Number(form.precioCompra)
    const venta = Number(form.precioVenta)
    if (compra < 0) {
      toast({ message: 'El precio de compra no puede ser negativo', type: 'error' })
      return
    }
    if (venta < 0) {
      toast({ message: 'El precio de venta no puede ser negativo', type: 'error' })
      return
    }
    if (venta < compra) {
      toast({ message: 'El precio de venta no puede ser menor al precio de compra', type: 'error' })
      return
    }
    enviandoRef.current = true
    setSaving(true)
    try {
      const dto = denormalizeProduct(editing ? { ...form, stockBase: stockBaseParaGuardar(stockGuardadoRef.current, editing) } : form)
      if (form.imagenes.length > 0) dto.imagenPrincipalUrl = form.imagenes[0]
      let productoId
      if (editing) {
        await productService.update(editing.id, dto)
        stockGuardadoRef.current = { editing, base: Number(form.stock) || 0 }
        productoId = editing.id
        toast({ message: 'Producto actualizado', type: 'success' })
      } else {
        const res = await productService.create(dto, claveAlta.configPara(dto))
        productoId = idDesdeRespuestaProducto(res.data)
        toast({ message: 'Producto creado', type: 'success' })
      }
      if (productoId && form.imagenes.length > 0) {
        await productService.sincronizarImagenes(productoId, form.imagenes)
      }
      editInitialFormRef.current = null
      stockGuardadoRef.current = null
      // Recién aquí: si el alta salió bien pero fallaron las imágenes, reintentar no debe crear otro producto.
      claveAlta.reiniciar()
      setModalOpen(false)
      void load()
    } catch (err: unknown) {
      const msg = mensajeErrorProducto(err, 'Error al guardar')
      const accion = accionErrorProducto(err)
      toast({
        message: msg,
        type: accion ? 'warning' : 'error',
        accion: accion && { label: accion.label, onClick: () => navigate(accion.ruta) },
      })
    } finally {
      enviandoRef.current = false
      setSaving(false)
    }
  }, [
    bodegas.length,
    claveAlta,
    editing,
    editInitialFormRef,
    form,
    load,
    navigate,
    setModalOpen,
    setSaving,
    toast,
  ])

  const handleDelete = useCallback((id: number, nombre: string) => {
    setDeleteTarget({ id, nombre })
  }, [setDeleteTarget])

  const confirmDelete = useCallback(async () => {
    if (!deleteTarget) return
    const { id } = deleteTarget
    setDeleteTarget(null)
    try {
      await productService.delete(id)
      toast({ message: 'Producto eliminado', type: 'success' })
      setProducts((prev) => prev.filter((p) => p.id !== id))
    } catch {
      toast({ message: 'Error al eliminar', type: 'error' })
    }
  }, [deleteTarget, setDeleteTarget, setProducts, toast])

  const handleImportBulk = useCallback(async (rows: unknown[]) => {
    await productService.importBulk(rows)
    void load(0)
  }, [load])

  const handleOfertaRapida = useCallback(async (producto: ProductoAdmin) => {
    try {
      const { data } = await ofertaService.aplicar(producto.id, true, PCT_OFERTA_RAPIDA)
      const pendiente = typeof data === 'object' && data !== null && 'pendiente' in data
        ? Boolean((data as { pendiente?: unknown }).pendiente)
        : false
      if (pendiente) {
        toast({ message: 'Oferta enviada — HOTCLICK revisa antes de publicar', type: 'success' })
        return
      }
      toast({ message: `Oferta de ${PCT_OFERTA_RAPIDA}% aplicada`, type: 'success' })
      void load()
    } catch (err: unknown) {
      toast({ message: mensajeErrorProducto(err, 'No se pudo enviar la oferta'), type: 'error' })
    }
  }, [load, toast])

  const handleOcultar = useCallback(async (producto: ProductoAdmin) => {
    const visible = producto.visibleCatalogo !== false
    try {
      await productService.toggleVisibleCatalogo(producto.id, !visible)
      setProducts((prev) => prev.map((p) => (
        p.id === producto.id ? { ...p, visibleCatalogo: !visible } : p
      )))
      toast({ message: visible ? 'Producto oculto del catálogo' : 'Producto visible de nuevo', type: 'success' })
    } catch (err: unknown) {
      toast({ message: mensajeErrorProducto(err, 'No se pudo cambiar la visibilidad'), type: 'error' })
    }
  }, [setProducts, toast])

  return {
    handleSave,
    handleDelete,
    confirmDelete,
    handleImportBulk,
    handleOfertaRapida,
    handleOcultar,
  }
}
