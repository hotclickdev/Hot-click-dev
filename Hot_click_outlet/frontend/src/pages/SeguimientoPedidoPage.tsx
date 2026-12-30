import { useCallback, useEffect, useReducer, useRef, useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { Helmet } from 'react-helmet-async'
import MainLayout from '@/layouts/MainLayout'
import Spinner from '@/components/ui/Spinner'
import IconoFigma from '@/components/comprador/IconoFigma'
import EstadoVacio from '@/components/comprador/estados/EstadoVacio'
import { IconoBuscarNada, IconoSinConexion } from '@/components/comprador/estados/iconosEstado'
import iconoCuenta from '@/assets/figma/comprador/seguimiento-cuenta.svg'
import { formatPrice } from '@/utils/format'
import { seguimientoPedidoService, type SeguimientoPedido } from '@/services/seguimientoPedidoService'
import PaqueteSeguimientoCard from './seguimiento/PaqueteSeguimientoCard'
import { CARGA_INICIAL, reducirCarga, type Carga, type EstadoActualizacion } from './seguimiento/seguimientoCarga'
import {
  RUTA_CREAR_CUENTA,
  contarEntregados,
  formatearFecha,
  seguimientoDesdeRespuesta,
  tokenConFormatoValido,
} from './seguimiento/seguimientoHelpers'

function statusDeError(err: unknown): number | undefined {
  return (err as { response?: { status?: number } })?.response?.status
}

/**
 * Seguimiento de pedido sin cuenta · móvil (Figma 44:1701). Se abre desde el enlace con token
 * de los correos de confirmación, guía y seguimiento. Sin dirección, teléfono ni datos de pago.
 */
export default function SeguimientoPedidoPage() {
  const { token } = useParams()
  const { t, i18n } = useTranslation()
  const [respuesta, dispatch] = useReducer(reducirCarga, CARGA_INICIAL)
  const [intento, setIntento] = useState(0)
  const tokenValido = tokenConFormatoValido(token)
  const tokenActualRef = useRef(token)

  useEffect(() => {
    tokenActualRef.current = token
    // Enlace nuevo: el pedido anterior no se muestra mientras llega el del enlace actual.
    dispatch({ tipo: 'enlaceNuevo' })
  }, [token])

  useEffect(() => {
    if (!tokenValido || !token) return
    let vigente = true
    seguimientoPedidoService.porToken(token)
      .then(({ data }) => {
        const pedido = seguimientoDesdeRespuesta(data)
        if (vigente) dispatch(pedido ? { tipo: 'consultaOk', pedido, token } : { tipo: 'consulta404' })
      })
      .catch((err: unknown) => {
        if (vigente) dispatch(statusDeError(err) === 404 ? { tipo: 'consulta404' } : { tipo: 'consultaError' })
      })
    return () => { vigente = false }
  }, [token, tokenValido, intento])

  const reintentar = useCallback(() => {
    dispatch({ tipo: 'reintento' })
    setIntento((n) => n + 1)
  }, [])

  /** Refresco silencioso desde «Reintentar»: consulta de nuevo, nunca confirma otra vez. */
  const reconsultar = useCallback(() => {
    dispatch({ tipo: 'reconsulta' })
    setIntento((n) => n + 1)
  }, [])

  const alConfirmar = useCallback((tokenConfirmado: string) => {
    dispatch({ tipo: 'confirmacionOk', token: tokenConfirmado })
    // Si la URL ya es de otro enlace, su consulta en curso no se cancela ni se repite.
    if (tokenConfirmado === tokenActualRef.current) setIntento((n) => n + 1)
  }, [])

  // Si la URL ya apunta a otro enlace, el pedido cargado no se muestra mientras llega el nuevo.
  const carga: Carga = !tokenValido
    ? { tipo: 'noEncontrado' }
    : respuesta.tipo === 'listo' && respuesta.token !== token
      ? { tipo: 'cargando' }
      : respuesta

  return (
    <MainLayout variante="marca" barraInferior={false}>
      <Helmet>
        <title>{t('comprador.seguimiento.tituloPagina')}</title>
        <meta name="robots" content="noindex, nofollow" />
        <meta name="referrer" content="no-referrer" />
      </Helmet>
      <div className="mx-auto w-full max-w-[560px]">
        {carga.tipo === 'cargando' && (
          <div className="flex justify-center py-32" role="status" aria-label={t('comprador.seguimiento.cargando')}>
            <Spinner size="xl" variante="figma" />
          </div>
        )}
        {carga.tipo === 'noEncontrado' && (
          <EstadoVacio
            nivel="h1"
            icono={<IconoBuscarNada />}
            titulo={t('comprador.seguimiento.noEncontradoTitulo')}
            texto={t('comprador.seguimiento.noEncontradoTexto')}
            accion={{ texto: t('comprador.seguimiento.irAlInicio'), to: '/' }}
            secundaria={{ texto: t('comprador.seguimiento.iniciarSesion'), to: '/login' }}
          />
        )}
        {carga.tipo === 'error' && (
          <EstadoVacio
            nivel="h1"
            icono={<IconoSinConexion />}
            titulo={t('comprador.seguimiento.errorTitulo')}
            texto={t('comprador.seguimiento.errorTexto')}
            accion={{ texto: t('comprador.seguimiento.reintentar'), onClick: reintentar }}
          />
        )}
        {carga.tipo === 'listo' && (
          <Seguimiento
            pedido={carga.pedido}
            idioma={i18n.language || 'es'}
            token={token ?? ''}
            actualizacion={carga.actualizacion}
            onConfirmado={alConfirmar}
            onReconsultar={reconsultar}
          />
        )}
      </div>
    </MainLayout>
  )
}

function Seguimiento({ pedido, idioma, token, actualizacion, onConfirmado, onReconsultar }: {
  pedido: SeguimientoPedido
  idioma: string
  token: string
  actualizacion: EstadoActualizacion
  onConfirmado: (tokenConfirmado: string) => void
  onReconsultar: () => void
}) {
  const { t } = useTranslation()
  const [confirmando, setConfirmando] = useState(false)
  const [falloConfirmar, setFalloConfirmar] = useState(false)
  const confirmandoRef = useRef(false)
  const tituloRef = useRef<HTMLHeadingElement>(null)
  const actualizacionAntes = useRef(actualizacion)
  const porConfirmar = pedido.paquetes.some((p) => p.puedeConfirmarRecibido)
  const confirmar = () => {
    if (confirmandoRef.current) return
    confirmandoRef.current = true
    const tokenConfirmado = token
    setConfirmando(true)
    setFalloConfirmar(false)
    seguimientoPedidoService.confirmarRecibido(tokenConfirmado)
      .then(() => onConfirmado(tokenConfirmado))
      .catch(() => setFalloConfirmar(true))
      // También al salir bien: si la reconsulta vuelve a ofrecer un paquete, el botón no queda bloqueado.
      .finally(() => {
        confirmandoRef.current = false
        setConfirmando(false)
      })
  }

  useEffect(() => {
    const antes = actualizacionAntes.current
    actualizacionAntes.current = actualizacion
    if (antes === 'enVuelo' && actualizacion !== 'enVuelo') tituloRef.current?.focus()
  }, [actualizacion])

  const encabezado = [
    pedido.numeroPedido,
    pedido.fechaPedido ? formatearFecha(pedido.fechaPedido, idioma) : null,
    pedido.total != null ? formatPrice(pedido.total) : null,
  ].filter(Boolean).join(' · ')

  return (
    <>
      <section className="flex flex-col gap-[6px] px-5 pb-[6px] pt-[18px]">
        <h1 ref={tituloRef} tabIndex={-1} className="font-display text-[20px] font-bold text-hc-n-900">{t('comprador.seguimiento.titulo')}</h1>
        <p className="text-[13px] text-hc-n-600">{encabezado}</p>
        <p className="text-[14px] font-semibold text-hc-blue-600">
          {t('comprador.seguimiento.paquetes', { count: pedido.paquetes.length })}
          {' · '}
          {t('comprador.seguimiento.entregados', { count: contarEntregados(pedido.paquetes) })}
        </p>
      </section>

      <ul className="flex flex-col gap-3 px-5 pb-2 pt-[10px]">
        {pedido.paquetes.map((paquete, i) => (
          <PaqueteSeguimientoCard key={`${paquete.tienda ?? ''}-${i}`} paquete={paquete} numero={i + 1} />
        ))}
      </ul>

      {porConfirmar && (
        <section className="px-5 py-2">
          <div className="flex flex-col gap-[10px] rounded-[14px] bg-hc-blue-50 p-4">
            <h2 className="text-[14px] font-semibold text-hc-blue-600">{t('comprador.seguimiento.confirmarRecibidoTitulo')}</h2>
            <p className="text-[13px] leading-[18px] text-hc-n-600">{t('comprador.seguimiento.confirmarRecibidoTexto')}</p>
            {falloConfirmar && <p role="alert" className="text-[13px] text-hc-n-900">{t('comprador.seguimiento.confirmarRecibidoError')}</p>}
            <button
              type="button"
              onClick={confirmar}
              disabled={confirmando}
              className="flex w-full items-center justify-center rounded-[12px] bg-hc-primary-boton py-[14px] text-[15px] font-semibold text-hc-n-0 hover:bg-hc-primary-boton-hover active:bg-hc-primary-boton-press disabled:opacity-60"
            >
              {t('comprador.seguimiento.confirmarRecibidoCta')}
            </button>
          </div>
        </section>
      )}

      {actualizacion === 'fallo' && (
        <section className="px-5 py-2">
          <div className="rounded-[14px] bg-hc-blue-50 p-4">
            <button
              type="button"
              onClick={onReconsultar}
              className="flex w-full items-center justify-center rounded-[12px] bg-hc-primary-boton py-[14px] text-[15px] font-semibold text-hc-n-0 hover:bg-hc-primary-boton-hover active:bg-hc-primary-boton-press"
            >
              {t('comprador.seguimiento.reintentar')}
            </button>
          </div>
        </section>
      )}

      {pedido.invitarCrearCuenta && (
        <section className="px-5 py-2">
          <div className="flex flex-col gap-[10px] rounded-[14px] bg-hc-blue-50 p-4">
            <div className="flex items-center gap-2 text-hc-blue-600">
              <IconoFigma src={iconoCuenta} size={18} />
              <h2 className="text-[14px] font-semibold">{t('comprador.seguimiento.crearCuentaTitulo')}</h2>
            </div>
            <p className="text-[13px] leading-[18px] text-hc-n-600">{t('comprador.seguimiento.crearCuentaTexto')}</p>
            <Link
              to={RUTA_CREAR_CUENTA}
              className="flex w-full items-center justify-center rounded-[12px] bg-hc-primary-boton py-[14px] text-[15px] font-semibold text-hc-n-0 hover:bg-hc-primary-boton-hover active:bg-hc-primary-boton-press"
            >
              {t('comprador.seguimiento.crearCuentaCta')}
            </Link>
          </div>
        </section>
      )}
      <div className="pb-6" aria-hidden="true" />
    </>
  )
}
