import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { formatPrice } from '@/utils/format'
import { leerComisionEfectivo, mesActual, rangoDelMes, type ComisionEfectivo } from './comisionEfectivo'
import { consolaService } from './consola'
import { Aviso, CAMPO, Carga, Metrica, TABLA, TABLA_CAJA, TARJETA, TD, TH } from './piezas'
import { textoPlan } from './textos'

/** Admin: cuánto sería la comisión por ventas en efectivo. Solo lectura; no hay botón de cobro. */
export default function ComisionEfectivoPlataforma() {
  const { t } = useTranslation()
  const [mes, setMes] = useState(mesActual)
  const [cargado, setCargado] = useState<{ mes: string; datos: ComisionEfectivo | null } | null>(null)

  useEffect(() => {
    let vigente = true
    const { desde, hasta } = rangoDelMes(mes)
    consolaService.comisionEfectivo(desde, hasta)
      .then((r) => { if (vigente) setCargado({ mes, datos: leerComisionEfectivo(r.data) }) })
      .catch(() => { if (vigente) setCargado({ mes, datos: null }) })
    return () => { vigente = false }
  }, [mes])

  const listo = cargado?.mes === mes
  return (
    <div className="flex flex-col gap-4">
      <section className={TARJETA}>
        <h2 className="font-display text-[17px] font-bold">{t('comisionEfectivo.titulo')}</h2>
        <p className="mt-2 text-sm text-hc-n-600">{t('comisionEfectivo.detalle')}</p>
        <label className="mt-3 flex max-w-[220px] flex-col gap-1 text-[13px] font-semibold text-hc-n-900">
          {t('comisionEfectivo.mes')}
          <input type="month" className={CAMPO} value={mes} max={mesActual()} onChange={(e) => { if (e.target.value) setMes(e.target.value) }} />
        </label>
      </section>
      <Aviso tono="azul">{t('comisionEfectivo.aviso')}</Aviso>
      {listo ? <Resultado datos={cargado.datos} /> : <Carga />}
    </div>
  )
}

function Resultado({ datos }: Readonly<{ datos: ComisionEfectivo | null }>) {
  const { t } = useTranslation()
  if (!datos) return <Aviso>{t('comisionEfectivo.error')}</Aviso>
  if (datos.lineas.length === 0) return <Aviso>{t('comisionEfectivo.vacio')}</Aviso>
  return (
    <>
      <div className="grid gap-3 sm:grid-cols-3">
        <Metrica icono="dinero" etiqueta={t('comisionEfectivo.ventas')} valor={String(datos.ventas)} />
        <Metrica icono="dinero" etiqueta={t('comisionEfectivo.base')} valor={formatPrice(datos.base)} />
        <Metrica icono="dinero" etiqueta={t('comisionEfectivo.comision')} valor={formatPrice(datos.comision)} />
      </div>
      <div className={TABLA_CAJA}>
        <table className={TABLA}>
          <thead>
            <tr>
              <th scope="col" className={TH}>{t('comisionEfectivo.negocio')}</th>
              <th scope="col" className={TH}>{t('comisionEfectivo.plan')}</th>
              <th scope="col" className={TH}>{t('comisionEfectivo.canal')}</th>
              <th scope="col" className={`${TH} text-right`}>{t('comisionEfectivo.ventas')}</th>
              <th scope="col" className={`${TH} text-right`}>{t('comisionEfectivo.base')}</th>
              <th scope="col" className={`${TH} text-right`}>{t('comisionEfectivo.tasa')}</th>
              <th scope="col" className={`${TH} text-right`}>{t('comisionEfectivo.comision')}</th>
            </tr>
          </thead>
          <tbody>
            {datos.lineas.map((l) => (
              <tr key={`${l.empresaId}-${l.canal}`}>
                <td className={TD}><Link className="font-semibold text-hc-blue-600" to={`/plataforma/negocios/${l.empresaId}`}>{l.nombre}</Link></td>
                <td className={TD}>{textoPlan(l.plan)}</td>
                <td className={TD}>{t(`comisionEfectivo.canales.${l.canal}`)}</td>
                <td className={`${TD} text-right`}>{l.ventas}</td>
                <td className={`${TD} text-right`}>{formatPrice(l.base)}</td>
                <td className={`${TD} text-right`}>{l.porcentaje.toLocaleString('es-CR')} %</td>
                <td className={`${TD} text-right font-semibold`}>{formatPrice(l.comision)}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </>
  )
}
