import { useEffect, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { usePuede } from '@/utils/capacidades'
import EnvioPropioCampos from './EnvioPropioCampos'
import { errorTarifaEnvioPropio, type EnvioPropioForm } from './envioPropioHelpers'
import { guardarEnvioPropioBodega } from './bodegasVendedorApi'
import { Boton } from './ui'

type Props = Readonly<{
  bodegaId: string
  envioPropio?: boolean
  tarifa?: number
}>

export function formEnvioPropioDesdeProps(envioPropio: boolean, tarifa: number): EnvioPropioForm {
  return { activo: envioPropio, tarifa: envioPropio && tarifa > 0 ? String(tarifa) : '' }
}

export function hayCambioEnvioPropio(base: EnvioPropioForm, valor: EnvioPropioForm): boolean {
  return valor.activo !== base.activo || valor.tarifa !== base.tarifa
}

export function mensajeErrorGuardarEnvioPropio(err: unknown, generico: string): string {
  const res = (err as { response?: { status?: number; data?: { message?: unknown } } } | null)?.response
  if (res?.status === 400 && typeof res.data?.message === 'string' && res.data.message.trim()) {
    return res.data.message
  }
  return generico
}

/** Editar o apagar el envío propio de una bodega que ya existe (PUT /api/bodegas/{id}). */
export default function EnvioPropioBodegaLista({ bodegaId, envioPropio = false, tarifa = 0 }: Props) {
  const puedeEditar = usePuede('editar')
  const { t } = useTranslation()
  const [base, setBase] = useState<EnvioPropioForm>(() => formEnvioPropioDesdeProps(envioPropio, tarifa))
  const [valor, setValor] = useState<EnvioPropioForm>(() => formEnvioPropioDesdeProps(envioPropio, tarifa))
  const [guardando, setGuardando] = useState(false)
  const [mensaje, setMensaje] = useState<string | null>(null)
  const cambio = hayCambioEnvioPropio(base, valor)
  const error = errorTarifaEnvioPropio(valor)
  const bodegaIdActivo = useRef(bodegaId)

  useEffect(() => {
    bodegaIdActivo.current = bodegaId
  })

  useEffect(() => {
    const confirmado = formEnvioPropioDesdeProps(envioPropio, tarifa)
    setBase(confirmado)
    setValor(confirmado)
    setMensaje(null)
  }, [bodegaId, envioPropio, tarifa])

  async function guardar() {
    setGuardando(true)
    setMensaje(null)
    try {
      await guardarEnvioPropioBodega(bodegaId, valor)
      if (bodegaIdActivo.current !== bodegaId) return
      setBase(valor)
      setMensaje(t('admin.vendedor.ubicacion.envioPropioGuardado'))
    } catch (err) {
      setMensaje(mensajeErrorGuardarEnvioPropio(err, t('admin.vendedor.ubicacion.envioPropioError')))
    } finally {
      setGuardando(false)
    }
  }

  if (!puedeEditar) return null

  return (
    <div>
      <EnvioPropioCampos valor={valor} onChange={(v) => { setValor(v); setMensaje(null) }} />
      {cambio ? (
        <div className="mt-2">
          <Boton onClick={() => void guardar()} disabled={guardando || error !== null}>
            {t('admin.vendedor.ubicacion.envioPropioGuardar')}
          </Boton>
        </div>
      ) : null}
      {mensaje ? <p className="mt-2 text-xs text-hc-muted" role="status">{mensaje}</p> : null}
    </div>
  )
}
