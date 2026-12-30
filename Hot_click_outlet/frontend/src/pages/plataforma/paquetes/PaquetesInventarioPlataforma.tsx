import { useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { inventarioPaqueteService } from '@/services/inventarioPaqueteService'
import type { Id } from '@/types/api'
import {
  Aviso, BOTON_PRIMARIO, BOTON_SECUNDARIO, CAMPO, Carga, Encabezado, PanelLateral, Segmento,
  TABLA, TABLA_CAJA, TD, TH,
} from '../piezas'
import PaqueteDetalle from './PaqueteDetalle'
import { ChipEstadoPaquete } from './ChipEstadoPaquete'
import {
  CREAR_VACIO, FILTROS_ESTADO, cuerpoCrear, destinoPaquete, filtrarPaquetes, paquetesSeguros,
  validarCrear, type FiltroEstado, type FormCrear,
} from './paquetesLogica'
import { mensajeDeError } from './mensajeError'

const CLAVE = ['plataforma', 'paquetes-inventario'] as const

/** Paquetes de inventario (digitalización): lista, alta y detalle con stock calculado. Solo ADMIN (guarda de /plataforma). */
export default function PaquetesInventarioPlataforma() {
  const { t } = useTranslation()
  const [filtro, setFiltro] = useState<FiltroEstado>('todos')
  const [creando, setCreando] = useState(false)
  const [abierto, setAbierto] = useState<Id | null>(null)

  const consulta = useQuery({
    queryKey: CLAVE,
    queryFn: async () => paquetesSeguros((await inventarioPaqueteService.listar()).data),
  })
  const filas = filtrarPaquetes(consulta.data ?? [], filtro)

  return (
    <div className="flex flex-col gap-4">
      <Encabezado
        titulo={t('paquetesInventario.titulo')}
        detalle={t('paquetesInventario.descripcion')}
        extra={<button type="button" className={BOTON_PRIMARIO} onClick={() => setCreando(true)}>{t('paquetesInventario.nuevo')}</button>}
      />
      <Segmento
        etiqueta={t('paquetesInventario.filtroEtiqueta')}
        opciones={FILTROS_ESTADO.map((id) => ({ id, label: t(`paquetesInventario.filtros.${id}`) }))}
        valor={filtro}
        onChange={(id) => setFiltro(id as FiltroEstado)}
      />
      {consulta.isLoading && <Carga />}
      {consulta.isError && (
        <div className="flex flex-wrap items-center gap-3">
          <Aviso tono="aviso">{t('paquetesInventario.lista.error')}</Aviso>
          <button type="button" className={BOTON_SECUNDARIO} onClick={() => void consulta.refetch()}>{t('paquetesInventario.lista.reintentar')}</button>
        </div>
      )}
      {consulta.isSuccess && filas.length === 0 && (
        <Aviso>{(consulta.data?.length ?? 0) === 0 ? t('paquetesInventario.lista.vacio') : t('paquetesInventario.lista.vacioFiltro')}</Aviso>
      )}
      {consulta.isSuccess && filas.length > 0 && (
        // `relative`: sin él, los textos sr-only de la tabla se salen de la caja con scroll y desbordan la página.
        <div className={`relative ${TABLA_CAJA}`}>
          <table className={TABLA}>
            <caption className="sr-only">{t('paquetesInventario.lista.caption')}</caption>
            <thead>
              <tr>
                <th scope="col" className={TH}>{t('paquetesInventario.lista.codigo')}</th>
                <th scope="col" className={`${TH} hidden sm:table-cell`}>{t('paquetesInventario.lista.destino')}</th>
                <th scope="col" className={TH}>{t('paquetesInventario.lista.estado')}</th>
                <th scope="col" className={`${TH} hidden text-right sm:table-cell`}>{t('paquetesInventario.lista.lineas')}</th>
                <th scope="col" className={TH}><span className="sr-only">{t('paquetesInventario.lista.acciones')}</span></th>
              </tr>
            </thead>
            <tbody>
              {filas.map((p) => (
                <tr key={p.id}>
                  <th scope="row" className={`${TD} text-left font-semibold text-hc-n-900`}>
                    <span className="font-mono">{p.codigo}</span>
                    {/* En móvil el negocio y las líneas van bajo el código, para que «Ver» quepa sin deslizar la tabla. */}
                    <span className="block max-w-[130px] truncate text-xs font-normal text-hc-n-600 sm:hidden">{destinoPaquete(p) || t('paquetesInventario.lista.sinDestino')}</span>
                    <span className="block text-xs font-normal text-hc-n-600 sm:hidden">{t('paquetesInventario.lista.lineas')}: {p.totalLineas}</span>
                  </th>
                  <td className={`${TD} hidden max-w-[260px] truncate sm:table-cell`}>{destinoPaquete(p) || t('paquetesInventario.lista.sinDestino')}</td>
                  <td className={TD}><ChipEstadoPaquete estado={p.estado} /></td>
                  <td className={`${TD} hidden text-right tabular-nums sm:table-cell`}>{p.totalLineas}</td>
                  <td className={`${TD} text-right`}>
                    <button type="button" className={`${BOTON_SECUNDARIO} min-h-11`} onClick={() => setAbierto(p.id)} aria-label={t('paquetesInventario.lista.verDe', { codigo: p.codigo })}>
                      {t('paquetesInventario.lista.ver')}
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      {creando && <CrearPaquete onCerrar={() => setCreando(false)} onCreado={(id) => { setCreando(false); setAbierto(id) }} />}
      {abierto != null && <PaqueteDetalle id={abierto} onCerrar={() => setAbierto(null)} />}
    </div>
  )
}

function CrearPaquete({ onCerrar, onCreado }: { onCerrar: () => void; onCreado: (id: number) => void }) {
  const { t } = useTranslation()
  const cliente = useQueryClient()
  const [form, setForm] = useState<FormCrear>(CREAR_VACIO)
  const [error, setError] = useState('')
  const crear = useMutation({
    mutationFn: () => inventarioPaqueteService.crear(cuerpoCrear(form)),
    onSuccess: async (resp) => {
      await cliente.invalidateQueries({ queryKey: CLAVE })
      const id = Number((resp.data as { id?: unknown } | undefined)?.id)
      if (Number.isSafeInteger(id)) onCreado(id)
      else onCerrar()
    },
    onError: (err) => setError(mensajeDeError(err, t('paquetesInventario.crear.errorServidor'))),
  })

  function enviar(evento: FormEvent) {
    evento.preventDefault()
    const invalido = validarCrear(form)
    if (invalido) {
      setError(t(`paquetesInventario.crear.errores.${invalido}`))
      return
    }
    setError('')
    crear.mutate()
  }

  return (
    <PanelLateral titulo={t('paquetesInventario.crear.titulo')} detalle={t('paquetesInventario.crear.detalle')} onCerrar={onCerrar}>
      <form className="grid gap-3" onSubmit={enviar} noValidate>
        <label className="grid gap-1 text-sm font-semibold text-hc-n-900">
          {t('paquetesInventario.crear.nombreTemporal')}
          <input className={CAMPO} value={form.nombreNegocioTemporal} maxLength={200} autoComplete="off"
            onChange={(e) => setForm({ ...form, nombreNegocioTemporal: e.target.value })} />
        </label>
        <label className="grid gap-1 text-sm font-semibold text-hc-n-900">
          {t('paquetesInventario.crear.empresaId')}
          <input className={CAMPO} inputMode="numeric" value={form.empresaId} autoComplete="off" aria-describedby="paq-empresa-ayuda"
            onChange={(e) => setForm({ ...form, empresaId: e.target.value })} />
          <span id="paq-empresa-ayuda" className="text-xs font-normal text-hc-n-600">{t('paquetesInventario.crear.empresaAyuda')}</span>
        </label>
        <label className="grid gap-1 text-sm font-semibold text-hc-n-900">
          {t('paquetesInventario.crear.notas')}
          <textarea className={`${CAMPO} min-h-24 py-2`} value={form.notas} maxLength={2000}
            onChange={(e) => setForm({ ...form, notas: e.target.value })} />
        </label>
        {error && <p role="alert" className="text-sm font-semibold text-hc-primary-text">{error}</p>}
        <div className="flex flex-wrap gap-2">
          <button type="submit" className={BOTON_PRIMARIO} disabled={crear.isPending}>
            {crear.isPending ? t('paquetesInventario.crear.guardando') : t('paquetesInventario.crear.guardar')}
          </button>
          <button type="button" className={BOTON_SECUNDARIO} onClick={onCerrar}>{t('paquetesInventario.crear.cancelar')}</button>
        </div>
      </form>
    </PanelLateral>
  )
}
