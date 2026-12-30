import { useQuery } from '@tanstack/react-query'
import { useTranslation } from 'react-i18next'
import { cargarProductosVendedor } from '@/prototipo/compartido/catalogoVendedorApi'
import { LIMITES_CONTENIDO } from '@/services/contenidoService'
import { chipOpcion, TARJETA, TEXTO_ERROR } from './estilos'
import VistaPrevia from './VistaPrevia'
import type { ErroresContenido, FormularioContenido } from './contenidoValidacion'

type Props = Readonly<{
  form: FormularioContenido
  errores: ErroresContenido
  portada: string | null
  onCambio: (cambios: Partial<FormularioContenido>) => void
}>

/** Paso 4: hasta 3 productos del propio catálogo y vista previa. */
export default function PasoProductos({ form, errores, portada, onCambio }: Props) {
  const { t } = useTranslation()
  const { data: productos = [], isLoading, isError } = useQuery({
    queryKey: ['contenido', 'catalogo-vendedor'],
    queryFn: cargarProductosVendedor,
    staleTime: 60_000,
  })
  const elegidos = new Set(form.productoIds)

  const alternar = (id: number) => {
    if (elegidos.has(id)) onCambio({ productoIds: form.productoIds.filter((x) => x !== id) })
    else if (form.productoIds.length < LIMITES_CONTENIDO.productos) onCambio({ productoIds: [...form.productoIds, id] })
  }

  return (
    <div className="flex flex-col gap-5">
      <section className="flex flex-col gap-3" aria-labelledby="contenido-productos-titulo">
        <h3 id="contenido-productos-titulo" className="font-display text-base font-bold text-hc-text">{t('contenido.productos.titulo')}</h3>
        <p className="text-sm text-hc-muted">{t('contenido.productos.ayuda', { max: LIMITES_CONTENIDO.productos })}</p>
        {isLoading && <p className="text-sm text-hc-muted">{t('contenido.productos.cargando')}</p>}
        {isError && <p role="alert" className={TEXTO_ERROR}>{t('contenido.productos.error')}</p>}
        {!isLoading && !isError && productos.length === 0 && <p className="text-sm text-hc-muted">{t('contenido.productos.vacio')}</p>}
        <div className="flex flex-wrap gap-2" role="group" aria-labelledby="contenido-productos-titulo">
          {productos.map((p) => {
            const id = Number(p.id)
            const activo = elegidos.has(id)
            return (
              <button
                key={String(p.id)}
                type="button"
                aria-pressed={activo}
                disabled={!activo && form.productoIds.length >= LIMITES_CONTENIDO.productos}
                className={`${chipOpcion(activo)} disabled:opacity-50`}
                onClick={() => alternar(id)}
              >
                {p.nombre}
              </button>
            )
          })}
        </div>
        <p className="text-xs text-hc-muted">
          {t('contenido.productos.contador', { cantidad: form.productoIds.length, max: LIMITES_CONTENIDO.productos })}
        </p>
        {errores.productos && <p role="alert" className={TEXTO_ERROR}>{t(`contenido.validacion.${errores.productos}`, { max: LIMITES_CONTENIDO.productos })}</p>}
      </section>

      <section className={TARJETA} aria-labelledby="contenido-previa-titulo">
        <h3 id="contenido-previa-titulo" className="mb-3 font-display text-base font-bold text-hc-text">{t('contenido.productos.vistaPrevia')}</h3>
        <VistaPrevia form={form} portada={portada} nombresProductos={productos.filter((p) => elegidos.has(Number(p.id))).map((p) => p.nombre)} />
      </section>
    </div>
  )
}
