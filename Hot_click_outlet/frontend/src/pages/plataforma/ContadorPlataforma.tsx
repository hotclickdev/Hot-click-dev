import { useEffect, useState } from 'react'
import { contadorService, datos } from '@/services/contadorService'
import { fiscalService, type ReglasFiscales } from '@/services/fiscalService'
import { AVISO_LEGAL } from './contador'
import { ContadorAjustes } from './ContadorAjustes'
import { ContadorBorrador, ContadorEsteMes } from './ContadorEsteMes'
import { ContadorCalculadora, ContadorCalendario, ContadorChat, ContadorHacienda } from './ContadorHerramientas'
import { AvisoLegal } from './ContadorPiezas'
import { Chip, Encabezado, Segmento } from './piezas'

const PESTANAS = [
  { id: 'mes', label: 'Este mes' },
  { id: 'borrador', label: 'Borrador' },
  { id: 'calendario', label: 'Calendario' },
  { id: 'calculadora', label: 'Calculadora' },
  { id: 'chat', label: 'Pregúntale al contador' },
  { id: 'hacienda', label: 'Confirmar con Hacienda' },
  { id: 'ajustes', label: 'Ajustes' },
]

type AvisoApp = { id: number; titulo: string; mensaje: string; venceEl: string; leido: boolean }

/** Contador IA (solo ADMIN): ayuda y prepara; nunca presenta, paga ni borra nada. */
export default function ContadorPlataforma() {
  const [pestana, setPestana] = useState('mes')
  const [regimen, setRegimen] = useState('SIMPLIFICADO')
  const [avisos, setAvisos] = useState<AvisoApp[]>([])

  useEffect(() => {
    fiscalService.getReglas()
      .then((r) => {
        const reglas = datos<ReglasFiscales>(r)
        if (reglas?.regimen) setRegimen(reglas.regimen)
      })
      .catch((err: unknown) => console.error(err))
    contadorService.avisos()
      .then((r) => setAvisos((datos<{ avisos: AvisoApp[] }>(r)?.avisos ?? []).filter((a) => !a.leido)))
      .catch((err: unknown) => console.error(err))
  }, [])

  async function leer(id: number) {
    try {
      await contadorService.avisoLeido(id)
      setAvisos((a) => a.filter((x) => x.id !== id))
    } catch (err) {
      console.error(err)
    }
  }

  return (
    <div className="flex flex-col gap-3.5">
      <Encabezado
        titulo="Contador IA"
        detalle="Cifras de los comprobantes aceptados y de los valores que configurás."
        extra={<Chip tono="azul">{`Régimen activo: ${regimen === 'TRADICIONAL' ? 'tradicional' : 'Simplificado (RTS)'}`}</Chip>}
      />
      <AvisoLegal texto={AVISO_LEGAL} />
      {avisos.length > 0 && (
        <ul className="flex flex-col gap-2" aria-label="Avisos de vencimiento">
          {avisos.map((a) => (
            <li key={a.id} className="grid grid-cols-[auto_1fr] items-center gap-3 rounded-[14px] border border-hc-n-200 bg-hc-surface px-3.5 py-3 sm:grid-cols-[auto_1fr_auto]">
              <span aria-hidden="true" className="grid size-11 place-items-center rounded-[12px] bg-hc-danger-bg font-display text-lg font-extrabold text-hc-primary-text">!</span>
              <span className="min-w-0 text-sm">
                <b className="block text-hc-n-900">{a.titulo}</b>
                <span className="text-hc-n-500">{a.mensaje}</span>
              </span>
              <button type="button" className="col-span-2 min-h-10 justify-self-start rounded-[12px] border border-hc-n-200 bg-hc-surface px-3 text-sm font-semibold text-hc-n-900 hover:border-hc-n-400 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-hc-blue-600 sm:col-span-1" onClick={() => leer(a.id)}>Marcar como leído</button>
            </li>
          ))}
        </ul>
      )}
      <Segmento opciones={PESTANAS} valor={pestana} onChange={setPestana} etiqueta="Herramientas del contador" />
      <div role="tabpanel">
        {pestana === 'mes' && <ContadorEsteMes />}
        {pestana === 'borrador' && <ContadorBorrador regimen={regimen} />}
        {pestana === 'calendario' && <ContadorCalendario />}
        {pestana === 'calculadora' && <ContadorCalculadora />}
        {pestana === 'chat' && <ContadorChat />}
        {pestana === 'hacienda' && <ContadorHacienda />}
        {pestana === 'ajustes' && <ContadorAjustes />}
      </div>
    </div>
  )
}
