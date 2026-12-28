import { useState } from 'react'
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

/** Editar o apagar el envío propio de una bodega que ya existe (PUT /api/bodegas/{id}). */
export default function EnvioPropioBodegaLista({ bodegaId, envioPropio = false, tarifa = 0 }: Props) {
  const puedeEditar = usePuede('editar')
  const { t } = useTranslation()
  const inicial: EnvioPropioForm = { activo: envioPropio, tarifa: envioPropio && tarifa > 0 ? String(tarifa) : '' }
  const [valor, setValor] = useState<EnvioPropioForm>(inicial)
  const [guardando, setGuardando] = useState(false)
  const [mensaje, setMensaje] = useState<string | null>(null)
  const cambio = valor.activo !== inicial.activo || valor.tarifa !== inicial.tarifa
  const error = errorTarifaEnvioPropio(valor)

  async function guardar() {
    setGuardando(true)
    setMensaje(null)
    try {
      await guardarEnvioPropioBodega(bodegaId, valor)
      setMensaje(t('admin.vendedor.ubicacion.envioPropioGuardado'))
    } catch {
      setMensaje(t('admin.vendedor.ubicacion.envioPropioError'))
    } finally {
      setGuardando(false)
    }
  }

  return (
    <div>
      {puedeEditar ? (
        <>
          <EnvioPropioCampos valor={valor} onChange={(v) => { setValor(v); setMensaje(null) }} />
          {cambio ? (
            <div className="mt-2">
              <Boton onClick={() => void guardar()} disabled={guardando || error !== null}>
                {t('admin.vendedor.ubicacion.envioPropioGuardar')}
              </Boton>
            </div>
          ) : null}
          {mensaje ? <p className="mt-2 text-xs text-hc-muted" role="status">{mensaje}</p> : null}
        </>
      ) : null}
    </div>
  )
}
