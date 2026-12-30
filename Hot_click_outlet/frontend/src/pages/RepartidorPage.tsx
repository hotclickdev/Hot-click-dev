import { useCallback, useEffect, useState } from 'react'
import { useParams } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import QrPagina from '@/features/qr-negocio/QrPagina'
import { formatPrice } from '@/utils/format'
import CobroQrParada from '@/features/repartidor/CobroQrParada'
import {
  MOTIVO_MAX, estadoCobroQr, fechaRuta, leerColones, ordenarParadas, repartidorService, urlMapaDireccion, urlWhatsapp,
  type Parada, type RutaPublica,
} from '@/features/repartidor/rutasReparto'
import { decidirCarga, paradasHechas } from './repartidorCarga'

const BOTON = 'inline-flex min-h-11 flex-1 items-center justify-center rounded-[12px] px-3 text-sm font-semibold'
const BOTON_PRIMARIO = `${BOTON} bg-hc-primary-boton text-white hover:bg-hc-primary-boton-hover active:bg-hc-primary-boton-press disabled:bg-hc-primary-boton-inactivo`
const BOTON_SECUNDARIO = `${BOTON} border border-hc-n-200 bg-hc-n-0 text-hc-n-900 disabled:opacity-60`
const CAMPO = 'min-h-11 w-full rounded-[12px] border border-hc-n-200 bg-hc-n-0 px-3 text-[16px] text-hc-n-900 outline-none focus:border-hc-blue-600'

/**
 * Ruta del repartidor por enlace (`/repartidor/:token`), sin cuenta ni contraseña.
 * Solo muestra lo que manda el backend para entregar: comprador, dirección, negocio y efectivo a cobrar.
 */
export default function RepartidorPage() {
  const { token = '' } = useParams()
  const { t, i18n } = useTranslation()
  const [ruta, setRuta] = useState<RutaPublica | null>(null)
  const [estado, setEstado] = useState<'carga' | 'listo' | 'invalido' | 'sinSenal' | 'fallo'>('carga')

  const cargar = useCallback(() => {
    repartidorService.ver(token)
      .then((r) => { setRuta(r); setEstado('listo') })
      .catch((e) => setEstado((prev) => decidirCarga(e, prev === 'listo' || prev === 'sinSenal')))
  }, [token])

  useEffect(() => { cargar() }, [cargar])

  return (
    <QrPagina>
      <div className="flex flex-col gap-3 p-4">
        <h1 className="font-display text-[20px] font-bold text-hc-n-900">{t('repartidorRuta.titulo')}</h1>
        {estado === 'carga' && <p className="text-sm text-hc-n-600">{t('repartidorRuta.cargando')}</p>}
        {estado === 'invalido' && <p className="rounded-[14px] bg-hc-n-0 p-4 text-sm text-hc-n-900">{t('repartidorRuta.invalido')}</p>}
        {estado === 'fallo' && (
          <div className="flex flex-col gap-2">
            <p className="rounded-[14px] bg-hc-n-0 p-4 text-sm text-hc-n-900">{t('repartidorRuta.falloCarga')}</p>
            <button type="button" className={BOTON_SECUNDARIO} onClick={cargar}>{t('repartidorRuta.reintentar')}</button>
          </div>
        )}
        {(estado === 'listo' || estado === 'sinSenal') && ruta && (
          <>
            {estado === 'sinSenal' && (
              <div className="flex flex-col gap-2 rounded-[14px] bg-hc-warning-bg p-4">
                <p role="status" className="text-sm text-hc-n-900">{t('repartidorRuta.sinSenal')}</p>
                <button type="button" className={BOTON_SECUNDARIO} onClick={cargar}>{t('repartidorRuta.reintentar')}</button>
              </div>
            )}
            <p className="text-sm text-hc-n-600">{t('repartidorRuta.resumen', { nombre: ruta.repartidor, fecha: fechaRuta(ruta.fecha, i18n.language), count: ruta.paradas.length })}</p>
            <p className="text-sm font-semibold text-hc-n-900">{t('repartidorRuta.avance', { hechas: paradasHechas(ruta.paradas), total: ruta.paradas.length })}</p>
            {ruta.paradas.length === 0 && <p className="text-sm">{t('repartidorRuta.sinParadas')}</p>}
            <ol className="flex flex-col gap-3">
              {ordenarParadas(ruta.paradas).map((p) => (
                <ParadaTarjeta key={p.pedidoId} token={token} parada={p} alCambiar={cargar} />
              ))}
            </ol>
          </>
        )}
      </div>
    </QrPagina>
  )
}

function ParadaTarjeta({ token, parada, alCambiar }: Readonly<{ token: string; parada: Parada; alCambiar: () => void }>) {
  const { t } = useTranslation()
  const [modo, setModo] = useState<'nada' | 'entregar' | 'fallo'>('nada')
  const [valor, setValor] = useState('')
  const [error, setError] = useState('')
  const [enviando, setEnviando] = useState(false)
  const qr = estadoCobroQr(parada)
  // M-QR: con un QR abierto la parada no se cierra ni se reporta efectivo hasta que se pague o se cancele.
  const pendiente = parada.resultado === 'PENDIENTE' && qr !== 'abierto'
  const direccion = [parada.direccion.texto, parada.direccion.referencias].filter(Boolean).join(' · ')
  const waComprador = urlWhatsapp(parada.comprador.telefono)
  const telComprador = parada.comprador.telefono?.replace(/[^\d+]/g, '')
  const telNegocio = parada.negocio.telefono?.replace(/[^\d+]/g, '')

  async function confirmar() {
    setError('')
    let peticion: Promise<unknown>
    if (modo === 'entregar') {
      let efectivo: number | undefined
      if (parada.cobrarEfectivo > 0) {
        const leido = leerColones(valor)
        if (leido === null) { setError(t('repartidorRuta.errorEfectivo')); return }
        efectivo = leido
      }
      peticion = repartidorService.entregado(token, parada.pedidoId, efectivo)
    } else {
      const motivo = valor.trim()
      if (!motivo) { setError(t('repartidorRuta.errorMotivo')); return }
      peticion = repartidorService.noEntregado(token, parada.pedidoId, motivo.slice(0, MOTIVO_MAX))
    }
    setEnviando(true)
    try {
      await peticion
      setModo('nada')
      setValor('')
      alCambiar()
    } catch {
      setError(t('repartidorRuta.errorGuardar'))
    } finally {
      setEnviando(false)
    }
  }

  return (
    <li className="rounded-[14px] border border-hc-n-200 bg-hc-n-0 p-4">
      <div className="flex items-start justify-between gap-2">
        <p className="font-display text-base font-bold text-hc-n-900">
          {t('repartidorRuta.parada', { orden: parada.orden, numero: parada.numeroPedido })}
        </p>
        <span className="whitespace-nowrap rounded-full bg-hc-n-100 px-2.5 py-0.5 text-xs font-semibold text-hc-n-600">
          {t(`repartidorRuta.resultado.${parada.resultado}`)}
        </span>
      </div>

      {parada.cobrarEfectivo > 0 && qr !== 'pagado' && (
        <p className="mt-3 rounded-[12px] bg-hc-warning-bg px-3 py-2 text-hc-n-900">
          <span className="block text-xs font-semibold">{t('repartidorRuta.cobrar')}</span>
          <span className="font-display text-[24px] font-extrabold">{formatPrice(parada.cobrarEfectivo)}</span>
        </p>
      )}
      {parada.cobrarEfectivo <= 0 && qr !== 'pagado' && (
        <p className="mt-3 rounded-[12px] bg-hc-success-bg px-3 py-2 text-sm font-semibold text-hc-success-text">{t('repartidorRuta.yaPagado')}</p>
      )}
      {qr && <CobroQrParada token={token} parada={parada} alCambiar={alCambiar} />}

      <section className="mt-3 text-sm text-hc-n-900">
        <h2 className="text-xs font-semibold text-hc-n-600">{t('repartidorRuta.comprador')}</h2>
        <p className="font-semibold">{parada.comprador.nombre}</p>
        <p>{direccion}</p>
        <div className="mt-2 flex flex-wrap gap-2">
          <a className={BOTON_SECUNDARIO} href={urlMapaDireccion(parada.direccion.texto)} target="_blank" rel="noopener noreferrer">{t('repartidorRuta.mapa')}</a>
          {telComprador && <a className={BOTON_SECUNDARIO} href={`tel:${telComprador}`}>{t('repartidorRuta.llamar')}</a>}
          {waComprador && <a className={BOTON_SECUNDARIO} href={waComprador} target="_blank" rel="noopener noreferrer">{t('repartidorRuta.whatsapp')}</a>}
        </div>
      </section>

      <section className="mt-3 text-sm text-hc-n-900">
        <h2 className="text-xs font-semibold text-hc-n-600">{t('repartidorRuta.negocio')}</h2>
        <p className="font-semibold">{parada.negocio.nombre}</p>
        {parada.negocio.direccionRecogida && <p>{t('repartidorRuta.recoger', { direccion: parada.negocio.direccionRecogida })}</p>}
        {telNegocio && <a className="mt-1 inline-flex min-h-11 items-center font-semibold text-hc-blue-600" href={`tel:${telNegocio}`}>{t('repartidorRuta.llamarNegocio')}</a>}
      </section>

      {pendiente && modo === 'nada' && (
        <div className="mt-4 flex gap-2">
          <button type="button" className={BOTON_PRIMARIO} onClick={() => { setModo('entregar'); setValor(''); setError('') }}>{t('repartidorRuta.entregado')}</button>
          <button type="button" className={BOTON_SECUNDARIO} onClick={() => { setModo('fallo'); setValor(''); setError('') }}>{t('repartidorRuta.noEntregado')}</button>
        </div>
      )}

      {pendiente && modo !== 'nada' && (
        <div className="mt-4 flex flex-col gap-2">
          {(modo === 'fallo' || parada.cobrarEfectivo > 0) && (
            <label className="text-xs font-semibold text-hc-n-600">
              {modo === 'entregar' ? t('repartidorRuta.efectivoRecibido') : t('repartidorRuta.motivo')}
              <input
                className={`${CAMPO} mt-1`}
                value={valor}
                onChange={(e) => setValor(e.target.value)}
                inputMode={modo === 'entregar' ? 'numeric' : 'text'}
                maxLength={modo === 'fallo' ? MOTIVO_MAX : 12}
              />
            </label>
          )}
          {modo === 'entregar' && parada.cobrarEfectivo === 0 && <p className="text-sm">{t('repartidorRuta.confirmarEntrega')}</p>}
          {error && <p role="alert" className="text-sm text-hc-primary-text">{error}</p>}
          <div className="flex gap-2">
            <button type="button" className={BOTON_PRIMARIO} disabled={enviando} onClick={() => void confirmar()}>{t('repartidorRuta.confirmar')}</button>
            <button type="button" className={BOTON_SECUNDARIO} disabled={enviando} onClick={() => setModo('nada')}>{t('repartidorRuta.cancelar')}</button>
          </div>
        </div>
      )}
    </li>
  )
}
