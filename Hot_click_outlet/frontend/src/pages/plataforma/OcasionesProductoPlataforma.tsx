import { useRef, useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { useQuery } from '@tanstack/react-query'
import { MAX_OCASIONES_PRODUCTO, ocasionService } from '@/services/ocasionService'
import { productService } from '@/services/productService'
import { alternarOcasion, idProductoValido, mismasOcasiones, nombreOcasion } from '@/pages/ocasion/ocasionHelpers'
import { Aviso, BOTON_PRIMARIO, BOTON_SECUNDARIO, CAMPO, Carga, Encabezado, TARJETA } from './piezas'

type Fase = { tipo: 'quieto' } | { tipo: 'cargando' } | { tipo: 'error'; clave: string } | { tipo: 'listo' }

/**
 * Edición de las ocasiones de UN producto. Solo ADMIN de plataforma (el servidor lo exige: los negocios no editan
 * ocasiones). Máximo 3 por producto; lista vacía las quita. Detrás de `VITE_FF_OCASIONES`.
 */
export default function OcasionesProductoPlataforma() {
  const { t, i18n } = useTranslation()
  const [entrada, setEntrada] = useState('')
  const [productoId, setProductoId] = useState<number | null>(null)
  const [nombre, setNombre] = useState<string | null>(null)
  const [original, setOriginal] = useState<string[]>([])
  const [elegidas, setElegidas] = useState<string[]>([])
  const [fase, setFase] = useState<Fase>({ tipo: 'quieto' })
  const [guardando, setGuardando] = useState(false)
  const [mensaje, setMensaje] = useState<{ ok: boolean; texto: string } | null>(null)
  // Id del producto que se está mostrando: toda respuesta de otro id (tardía) se descarta.
  const idActual = useRef<number | null>(null)
  const lista = useQuery({ queryKey: ['ocasiones-admin'], queryFn: ocasionService.adminListar, staleTime: 60_000 })

  const buscar = async (e: FormEvent) => {
    e.preventDefault()
    setMensaje(null)
    if (guardando) return
    const id = idProductoValido(entrada)
    if (id === null) {
      idActual.current = null
      setProductoId(null)
      setFase({ tipo: 'error', clave: 'ocasionesAdmin.idInvalido' })
      return
    }
    idActual.current = id
    setFase({ tipo: 'cargando' })
    setNombre(null)
    try {
      const slugs = await ocasionService.adminDeProducto(id)
      if (idActual.current !== id) return
      setProductoId(id)
      setOriginal(slugs)
      setElegidas(slugs)
      setFase({ tipo: 'listo' })
      // El nombre es solo de ayuda: si el producto no está visible en el catálogo, se edita igual por su número.
      productService.getById(id)
        .then((r) => { if (idActual.current === id) setNombre(r.data?.nombre ?? null) })
        .catch(() => { if (idActual.current === id) setNombre(null) })
    } catch (err) {
      if (idActual.current !== id) return
      setProductoId(null)
      const estado = (err as { response?: { status?: number } }).response?.status
      setFase({ tipo: 'error', clave: estado === 404 ? 'ocasionesAdmin.noEncontrado' : 'ocasionesAdmin.errorCarga' })
    }
  }

  const guardar = async () => {
    if (productoId === null || guardando) return
    const id = productoId
    setGuardando(true)
    setMensaje(null)
    try {
      const guardadas = await ocasionService.adminFijar(id, elegidas)
      if (idActual.current !== id) return
      setOriginal(guardadas)
      setElegidas(guardadas)
      setMensaje({ ok: true, texto: t('ocasionesAdmin.guardado') })
    } catch (err) {
      if (idActual.current !== id) return
      const estado = (err as { response?: { status?: number } }).response?.status
      setMensaje({ ok: false, texto: t(estado === 400 ? 'ocasionesAdmin.rechazado' : 'ocasionesAdmin.errorGuardar') })
    } finally {
      setGuardando(false)
    }
  }

  const idioma = i18n.resolvedLanguage ?? 'es'
  const sinCambios = mismasOcasiones(original, elegidas)
  const alTope = elegidas.length >= MAX_OCASIONES_PRODUCTO

  return (
    <div className="flex flex-col gap-4">
      <Encabezado titulo={t('ocasionesAdmin.titulo')} detalle={t('ocasionesAdmin.detalle', { max: MAX_OCASIONES_PRODUCTO })} />

      <form onSubmit={(e) => { void buscar(e) }} className={`${TARJETA} flex flex-wrap items-end gap-3`}>
        <label className="flex min-w-[200px] flex-1 flex-col gap-1 text-sm font-semibold text-hc-n-900">
          {t('ocasionesAdmin.productoId')}
          <input
            className={CAMPO}
            inputMode="numeric"
            autoComplete="off"
            value={entrada}
            onChange={(e) => setEntrada(e.target.value)}
            aria-invalid={fase.tipo === 'error' && fase.clave === 'ocasionesAdmin.idInvalido'}
            aria-describedby="ayuda-producto-id"
          />
        </label>
        <button type="submit" className={BOTON_SECUNDARIO} disabled={fase.tipo === 'cargando' || guardando}>{t('ocasionesAdmin.buscar')}</button>
        <p id="ayuda-producto-id" className="w-full text-xs text-hc-n-600">{t('ocasionesAdmin.productoIdAyuda')}</p>
      </form>

      {fase.tipo === 'cargando' && <Carga />}
      {fase.tipo === 'error' && <div role="alert"><Aviso tono="aviso">{t(fase.clave)}</Aviso></div>}
      {lista.isError && <div role="alert"><Aviso tono="aviso">{t('ocasionesAdmin.errorLista')}</Aviso></div>}

      {fase.tipo === 'listo' && productoId !== null && (
        <section aria-labelledby="ocasiones-producto" className={`${TARJETA} flex flex-col gap-3`}>
          <h2 id="ocasiones-producto" className="font-display text-base font-bold leading-[22px] text-hc-n-900">
            {nombre ? t('ocasionesAdmin.deProductoNombre', { id: productoId, nombre }) : t('ocasionesAdmin.deProducto', { id: productoId })}
          </h2>
          {lista.isLoading ? <Carga /> : (
            <fieldset className="flex flex-col gap-2">
              <legend className="text-sm text-hc-n-600">{t('ocasionesAdmin.contador', { count: elegidas.length, max: MAX_OCASIONES_PRODUCTO })}</legend>
              {(lista.data ?? []).map((o) => {
                const marcada = elegidas.includes(o.slug)
                // Una ocasión apagada que el producto ya tiene se puede quitar, pero no sumar.
                const bloqueada = guardando || (!marcada && (alTope || !o.activo))
                return (
                  <label key={o.slug} className={`flex min-h-11 items-center gap-3 rounded-[12px] border px-3 text-sm ${marcada ? 'border-hc-blue-600 bg-hc-blue-50' : 'border-hc-n-200'} ${bloqueada ? 'opacity-60' : ''}`}>
                    <input
                      type="checkbox"
                      className="size-5 accent-[var(--color-hc-blue-600)]"
                      checked={marcada}
                      disabled={bloqueada}
                      onChange={() => { setElegidas((previas) => alternarOcasion(previas, o.slug)); setMensaje(null) }}
                    />
                    <span className="font-semibold text-hc-n-900">{nombreOcasion(o, idioma)}</span>
                    {!o.activo && <span className="text-xs text-hc-n-600">{t('ocasionesAdmin.inactiva')}</span>}
                  </label>
                )
              })}
            </fieldset>
          )}
          <div className="flex flex-wrap items-center gap-3">
            <button type="button" className={BOTON_PRIMARIO} disabled={guardando || sinCambios} onClick={() => { void guardar() }}>
              {guardando ? t('ocasionesAdmin.guardando') : t('ocasionesAdmin.guardar')}
            </button>
            <button type="button" className={BOTON_SECUNDARIO} disabled={guardando || sinCambios} onClick={() => setElegidas(original)}>
              {t('ocasionesAdmin.descartar')}
            </button>
            <p role="status" className={`text-sm ${mensaje && !mensaje.ok ? 'text-hc-red-600' : 'text-hc-n-600'}`}>{mensaje?.texto ?? ''}</p>
          </div>
        </section>
      )}
    </div>
  )
}
