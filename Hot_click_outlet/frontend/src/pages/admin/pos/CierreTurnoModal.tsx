import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import Modal from '@/components/ui/Modal'
import { useToast } from '@/components/ui/Toast'
import { posService } from '@/services/posService'
import type { JsonBody } from '@/types/api'
import ConteoEfectivo from './ConteoEfectivo'
import StatBox from './StatBox'
import PosReporteModal from './PosReporteModal'
import { CheckIcon } from './posIcons'
import { colorDiferenciaPos, diferenciaCuadrePos, efectivoEsperadoPos, tonoDiferenciaPos } from './cierreTurnoPos'
import { formatMontoPos, mensajeValidacionPos, type PosCierre, type PosTurno, turnoDeRespuesta } from './posHelpers'

type Props = {
  open: boolean
  onClose: () => void
  /** Turno que el POS ya conoce; se refresca al abrir para traer los totales al día. */
  turno: PosTurno | null
  /** El turno quedó cerrado: el POS vuelve al estado «sin turno». */
  onCerrado: () => void
}

/** Cierre de turno dentro del POS: conteo de efectivo, diferencia, nota y confirmación. */
export default function CierreTurnoModal({ open, onClose, turno: turnoPos, onCerrado }: Props) {
  const { t } = useTranslation()
  const { showToast } = useToast()
  // Totales traídos del servidor al abrir; mientras llegan se usa el turno que ya tiene el POS.
  const [refrescado, setRefrescado] = useState<PosTurno | null>(null)
  const turno = refrescado ?? turnoPos
  const [saving, setSaving] = useState(false)
  const [montoDeclarado, setMontoDeclarado] = useState(0)
  const [notas, setNotas] = useState('')
  const [cerrado, setCerrado] = useState<PosCierre | null>(null)
  const [errorCerrar, setErrorCerrar] = useState(false)
  const [reporteAbierto, setReporteAbierto] = useState(false)
  // Un turno sin efectivo (fondo ₡0 y solo cobros por QR) se cierra declarando ₡0 de forma explícita.
  const [sinEfectivo, setSinEfectivo] = useState(false)

  useEffect(() => {
    if (!open) return
    let vivo = true
    posService.getCajaActiva()
      .then((res: unknown) => { if (vivo) setRefrescado(turnoDeRespuesta(res)) })
      .catch((err: unknown) => { console.error(err) /* se usa el turno que ya tiene el POS */ })
    return () => { vivo = false }
  }, [open])

  const cerrarModal = () => {
    if (saving) return
    onClose()
    setRefrescado(null)
    setCerrado(null)
    setMontoDeclarado(0)
    setNotas('')
    setSinEfectivo(false)
    setErrorCerrar(false)
  }

  const handleCerrar = async () => {
    if (!turno) { showToast(t('pos.caja.toastNoTurno'), 'error'); return }
    setSaving(true)
    setErrorCerrar(false)
    try {
      const res = await posService.cerrarCaja(turno.id as number | string, { montoDeclarado, notas } as JsonBody) as PosCierre
      setCerrado(res.data ?? res)
      showToast(t('pos.caja.toastCerrado'), 'success')
      onCerrado()
    } catch (err: unknown) {
      showToast(mensajeValidacionPos(err, t, t('pos.caja.toastErrorCerrar')), 'error')
      setErrorCerrar(true)
    } finally { setSaving(false) }
  }

  const titulo = cerrado ? t('pos.caja.turnoCerrado') : t('pos.caja.cerrarTurno')

  return (
    <>
      <Modal open={open} onClose={cerrarModal} title={titulo} size="md" variante="clasica">
        {cerrado ? (
          <ResumenCierre cierre={cerrado} onListo={cerrarModal} />
        ) : !turno ? (
          <p className="py-4 text-center text-sm" style={{ color: 'var(--hc-muted)' }}>{t('pos.caja.noHayTurno')}</p>
        ) : (
          <div className="space-y-4">
            <div className="grid grid-cols-2 gap-3">
              <StatBox label={t('pos.caja.efectivoCobrado')} value={turno.totalEfectivo} color="var(--hc-success-text)" />
              <StatBox label={t('pos.caja.sinpe')} value={turno.totalSinpe} color="var(--hc-accent)" />
              <StatBox label={t('pos.caja.tarjeta')} value={turno.totalTarjeta} color="var(--hc-accent)" />
              <StatBox label={t('pos.caja.transferencia')} value={turno.totalTransferencia} color="var(--hc-warning)" />
            </div>

            <div className="flex items-center justify-between rounded-xl px-4 py-3"
              style={{ backgroundColor: 'rgba(23,71,168,0.08)', border: '1px solid rgba(23,71,168,0.2)' }}>
              <div>
                <p className="text-xs" style={{ color: 'var(--hc-muted)' }}>{t('pos.caja.ventasDelTurno')}</p>
                <p className="text-2xl font-black" style={{ color: 'var(--hc-accent)' }}>{turno.numTransacciones ?? 0}</p>
              </div>
              <div className="text-right">
                <p className="text-xs" style={{ color: 'var(--hc-muted)' }}>{t('pos.caja.efectivoEsperado')}</p>
                <p className="text-lg font-bold tabular-nums" style={{ color: 'var(--hc-text)' }}>
                  ₡{formatMontoPos(efectivoEsperadoPos(turno))}
                </p>
              </div>
            </div>

            <div>
              <p className="mb-1 font-semibold" style={{ color: 'var(--hc-text)' }}>{t('pos.caja.contaFisico')}</p>
              <p className="mb-3 text-xs" style={{ color: 'var(--hc-muted)' }}>{t('pos.caja.incluyeInicial')}</p>
              <ConteoEfectivo label={t('pos.caja.totalContado')} onTotal={setMontoDeclarado} totalColor="var(--hc-accent)" />
            </div>

            <Diferencia diff={diferenciaCuadrePos(turno, montoDeclarado)} />

            <div>
              <label htmlFor="caja-notas" className="text-xs font-medium" style={{ color: 'var(--hc-muted)' }}>{t('pos.caja.notasLabel')}</label>
              <textarea id="caja-notas" value={notas} onChange={e => setNotas(e.target.value)} rows={2}
                placeholder={t('pos.caja.notasPh')}
                className="mt-1.5 w-full resize-none rounded-xl px-4 py-2.5 text-sm outline-none"
                style={{ backgroundColor: 'var(--hc-surface-2)', border: '1px solid var(--hc-border)', color: 'var(--hc-text)' }} />
            </div>

            {montoDeclarado === 0 && (
              <label className="flex items-center gap-2 text-sm" style={{ color: 'var(--hc-text)' }}>
                <input type="checkbox" checked={sinEfectivo} onChange={e => setSinEfectivo(e.target.checked)} className="h-5 w-5" />
                {t('pos.caja.sinEfectivo')}
              </label>
            )}

            <button type="button" onClick={handleCerrar} disabled={saving || (montoDeclarado === 0 && !sinEfectivo)}
              className="min-h-11 w-full rounded-xl py-3.5 text-sm font-bold transition-opacity hover:opacity-80 disabled:opacity-40"
              style={{ backgroundColor: 'var(--hc-primary-boton)', color: '#fff' }}>
              {saving ? t('pos.caja.cerrando') : montoDeclarado === 0 && !sinEfectivo ? t('pos.caja.contaPrimero') : t('pos.caja.confirmarCierre')}
            </button>

            {errorCerrar && (
              <div className="text-center">
                <button type="button" onClick={() => setReporteAbierto(true)}
                  className="text-xs font-semibold underline-offset-2 hover:underline"
                  style={{ color: 'var(--hc-muted)' }} aria-label={t('pos.reporte.botonAria')}>
                  {t('pos.header.reportar')}
                </button>
              </div>
            )}
          </div>
        )}
      </Modal>
      <PosReporteModal open={reporteAbierto} onClose={() => setReporteAbierto(false)} pasoActual="caja" />
    </>
  )
}

function Diferencia({ diff }: { diff: number | null }) {
  const { t } = useTranslation()
  if (diff === null) return null
  return (
    <div className="rounded-xl p-3" style={tonoDiferenciaPos(diff)} data-testid="cierre-diferencia">
      <p className="text-xs" style={{ color: 'var(--hc-muted)' }}>{t('pos.caja.diferenciaDetalle')}</p>
      <p className="mt-0.5 text-lg font-black tabular-nums" style={{ color: colorDiferenciaPos(diff) }}>
        {diff >= 0 ? '+' : ''}₡{formatMontoPos(diff)}
        <span className="ml-1.5 text-xs font-medium">
          {diff > 0 ? t('pos.caja.sobrantePlain') : diff < 0 ? t('pos.caja.faltantePlain') : t('pos.caja.cuadreExacto')}
        </span>
      </p>
    </div>
  )
}

function ResumenCierre({ cierre, onListo }: { cierre: PosCierre; onListo: () => void }) {
  const { t } = useTranslation()
  const diff = cierre.diferencia ?? 0
  return (
    <div className="space-y-4 text-center">
      <div className="mx-auto flex size-16 items-center justify-center rounded-2xl"
        style={{ backgroundColor: 'rgba(52,211,153,0.15)', border: '1px solid rgba(52,211,153,0.25)', color: 'var(--hc-success-text)' }}>
        <CheckIcon />
      </div>
      <div>
        <p className="mt-1 text-3xl font-black tabular-nums" style={{ color: 'var(--hc-text)' }}>
          ₡{formatMontoPos(cierre.montoDeclarado ?? 0)}
        </p>
        <p className="mt-1 text-sm" style={{ color: 'var(--hc-muted)' }}>{t('pos.caja.efectivoContado')}</p>
      </div>
      <div className="inline-block rounded-xl p-3" style={tonoDiferenciaPos(diff)}>
        <p className="text-xs" style={{ color: 'var(--hc-muted)' }}>{t('pos.caja.diferencia')}</p>
        <p className="text-lg font-black tabular-nums" style={{ color: colorDiferenciaPos(diff) }}>
          {diff >= 0 ? '+' : ''}₡{formatMontoPos(diff)}
          <span className="ml-1 text-xs font-medium">
            {diff > 0 ? t('pos.caja.sobrante') : diff < 0 ? t('pos.caja.faltante') : t('pos.caja.exacto')}
          </span>
        </p>
      </div>
      <button type="button" onClick={onListo}
        className="min-h-11 w-full rounded-2xl py-3.5 text-base font-black"
        style={{ background: 'var(--hc-blue-600)', color: '#fff' }}>
        {t('pos.caja.listo')}
      </button>
    </div>
  )
}
