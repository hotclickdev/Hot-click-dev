import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { rutasRepartoService } from '@/features/repartidor/rutasReparto'
import { urlAvisoNegocio, type AvisoNegocio } from '@/features/repartidor/mensajeAvisoNegocio'
import { BOTON_AZUL, BOTON_PRIMARIO } from './piezas'

/**
 * «Avisar al negocio»: por cada negocio de la ruta, un botón que abre WhatsApp con el texto ya escrito
 * (solo sus productos, el pedido, la entrega y la forma de pago). No se envía nada solo.
 */
export function AvisosNegocio({ rutaId }: Readonly<{ rutaId: number }>) {
  const { t } = useTranslation()
  const [avisos, setAvisos] = useState<AvisoNegocio[] | null>(null)
  const [cargando, setCargando] = useState(false)
  const [error, setError] = useState('')

  async function cargar() {
    setError('')
    setCargando(true)
    try {
      const lista = await rutasRepartoService.avisosNegocio(rutaId)
      setAvisos(Array.isArray(lista) ? lista : [])
    } catch {
      setError(t('rutasRepartoAdmin.avisoNegocio.error'))
    } finally {
      setCargando(false)
    }
  }

  if (avisos === null) {
    return (
      <div className="mt-3 flex flex-col gap-1">
        <button type="button" className={`${BOTON_AZUL} self-start`} disabled={cargando} onClick={() => void cargar()}>
          {cargando ? t('rutasRepartoAdmin.avisoNegocio.cargando') : t('rutasRepartoAdmin.avisoNegocio.ver')}
        </button>
        {error && <p role="alert" className="text-xs text-hc-primary-text">{error}</p>}
      </div>
    )
  }

  return (
    <section className="mt-3 flex flex-col gap-2 rounded-[12px] bg-hc-blue-50 p-3">
      <h3 className="text-sm font-semibold">{t('rutasRepartoAdmin.avisoNegocio.titulo')}</h3>
      <p className="text-xs text-hc-n-600">{t('rutasRepartoAdmin.avisoNegocio.ayuda')}</p>
      {avisos.length === 0 && <p className="text-sm text-hc-n-600">{t('rutasRepartoAdmin.avisoNegocio.vacio')}</p>}
      <ul className="flex flex-col gap-2">
        {avisos.map((a) => <FilaNegocio key={a.negocioId} aviso={a} />)}
      </ul>
    </section>
  )
}

function FilaNegocio({ aviso }: Readonly<{ aviso: AvisoNegocio }>) {
  const { t } = useTranslation()
  const url = urlAvisoNegocio(aviso)
  const nombre = aviso.nombre?.trim() || t('rutasRepartoAdmin.avisoNegocio.sinNombre')
  const pedidos = aviso.pedidos.map((p) => `#${p.numeroPedido ?? p.pedidoId}`).join(', ')
  return (
    <li className="flex flex-wrap items-center justify-between gap-2 border-t border-hc-blue-100 pt-2 text-sm">
      <span className="flex flex-col">
        <span className="font-semibold">{nombre}</span>
        <span className="text-xs text-hc-n-600">{pedidos}</span>
      </span>
      {url ? (
        <a className={BOTON_PRIMARIO} href={url} target="_blank" rel="noopener noreferrer">
          {t('rutasRepartoAdmin.avisoNegocio.boton')}
        </a>
      ) : (
        <span className="flex flex-col items-end gap-1">
          <button type="button" className={BOTON_PRIMARIO} disabled aria-describedby={`sin-tel-${aviso.negocioId}`}>
            {t('rutasRepartoAdmin.avisoNegocio.boton')}
          </button>
          <span id={`sin-tel-${aviso.negocioId}`} className="text-xs text-hc-primary-text">
            {t('rutasRepartoAdmin.avisoNegocio.sinTelefono')}
          </span>
        </span>
      )}
    </li>
  )
}
