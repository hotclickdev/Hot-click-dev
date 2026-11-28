import { useEffect, useState } from 'react'
import { contadorService, datos, type Borrador, type EsteMes, type Evento } from '@/services/contadorService'
import { colones, cuentaRegresiva, textoBorrador } from './contador'
import { BarraProgreso, BotonCopiar, EtiquetaVerificar } from './ContadorPiezas'
import { Aviso, Carga, Chip, Metrica, Resumen, TARJETA, TITULO } from './piezas'

function Fila({ etiqueta, valor, nota }: { etiqueta: string; valor: string; nota?: string }) {
  return (
    <div className="flex items-start justify-between gap-3 border-t border-hc-n-200 py-2.5 first:border-t-0">
      <span className="text-sm text-hc-n-900">
        {etiqueta}
        {nota && <span className="block text-xs text-hc-n-600">{nota}</span>}
      </span>
      <span className="whitespace-nowrap font-semibold tabular-nums text-hc-n-900">{valor}</span>
    </div>
  )
}

function Vencimiento({ evento }: { evento: Evento | null }) {
  if (!evento) return null
  return (
    <article className={`${TARJETA} flex flex-wrap items-center justify-between gap-3`}>
      <div className="flex min-w-0 items-center gap-3">
        <span aria-hidden="true" className={`grid h-11 min-w-11 place-items-center rounded-[12px] px-1.5 font-display text-lg font-extrabold tabular-nums ${evento.diasRestantes <= 3 ? 'bg-hc-danger-bg text-hc-primary-text' : 'bg-hc-blue-50 text-hc-blue-600'}`}>
          {evento.diasRestantes}
        </span>
        <div className="min-w-0">
          <p className="text-xs font-semibold uppercase tracking-[.06em] text-hc-n-600">Próximo vencimiento</p>
          <p className="font-semibold text-hc-n-900">{evento.titulo}</p>
          <p className="text-sm text-hc-n-600">{evento.fecha}{evento.corridoPorFinDeSemana ? ' (corrido por fin de semana)' : ''}</p>
        </div>
      </div>
      <div className="flex items-center gap-2">
        <Chip tono={evento.diasRestantes <= 3 ? 'alerta' : 'azul'}>{cuentaRegresiva(evento.diasRestantes)}</Chip>
        {evento.verificar && <EtiquetaVerificar />}
      </div>
    </article>
  )
}

/** La pantalla solo se arma si la respuesta trae la forma esperada (objeto con renta y su progreso). */
function esEsteMes(valor: unknown): valor is EsteMes {
  if (!valor || typeof valor !== 'object' || Array.isArray(valor)) return false
  const renta = (valor as { renta?: unknown }).renta
  if (!renta || typeof renta !== 'object' || Array.isArray(renta)) return false
  const r = renta as { progreso?: unknown; tramosDetalle?: unknown }
  if (!r.progreso || typeof r.progreso !== 'object' || !Array.isArray(r.tramosDetalle)) return false
  const rts = (valor as { rts?: unknown }).rts
  if (rts == null) return true
  if (typeof rts !== 'object' || Array.isArray(rts)) return false
  const t = rts as Record<string, unknown>
  return !!t.progresoTope && !!t.trimestreADeclarar && !!t.trimestreEnCurso
}

/** Pestaña «Este mes»: lo que corresponde al régimen activo, más renta. */
export function ContadorEsteMes() {
  const [d, setD] = useState<EsteMes | null>(null)
  const [error, setError] = useState(false)

  useEffect(() => {
    contadorService.esteMes()
      .then((r) => {
        const cuerpo = datos<EsteMes>(r)
        if (esEsteMes(cuerpo)) setD(cuerpo)
        else setError(true)
      })
      .catch((err: unknown) => { console.error(err); setError(true) })
  }, [])

  if (error) return <Aviso>No se pudieron cargar las cifras del mes.</Aviso>
  if (!d) return <Carga />
  const r = d.renta
  return (
    <div className="flex flex-col gap-4">
      <Vencimiento evento={d.proximoVencimiento} />
      {!d.comprasConDatos && (
        <Aviso tono="aviso">Todavía no hay facturas de los negocios registradas: las compras y el crédito de IVA salen en cero.</Aviso>
      )}
      {d.rts && (
        <section className={`${TARJETA} flex flex-col gap-3`}>
          <div className="flex flex-wrap items-center gap-2">
            <h2 className={TITULO}>Régimen Simplificado</h2>
            <EtiquetaVerificar />
          </div>
          <BarraProgreso
            pct={d.rts.progresoTope.pct}
            etiqueta={`Compras del año ${colones(d.rts.comprasAnio)} de ${colones(d.rts.progresoTope.tope)} (186 salarios base, IVA incluido)`}
            superado={d.rts.progresoTope.superado}
          />
          <Resumen etiqueta="Cuotas por trimestre">
            {[d.rts.trimestreADeclarar, d.rts.trimestreEnCurso].map((t, i) => (
              <Metrica
                key={`total-${t.anio}-${t.trimestre}`}
                etiqueta={`${i === 0 ? 'A declarar' : 'En curso'} · ${t.anio} T${t.trimestre}`}
                valor={t.mensaje ? '—' : colones(t.cuotaTotal)}
                nota="Total del trimestre"
              />
            ))}
          </Resumen>
          {[d.rts.trimestreADeclarar, d.rts.trimestreEnCurso].map((t, i) => (
            <div key={`${t.anio}-${t.trimestre}`} className="rounded-[12px] border border-hc-n-200 px-3.5 py-2">
              <p className="pt-1 text-[13px] font-semibold text-hc-n-600">
                {i === 0 ? 'Trimestre a declarar' : 'Trimestre en curso'}: {t.anio} T{t.trimestre}
              </p>
              <Fila etiqueta="Compras del trimestre (IVA incluido)" valor={colones(t.compras)} />
              {t.mensaje ? (
                <p className="my-2 rounded-[10px] bg-hc-danger-bg px-2.5 py-1.5 text-sm font-semibold text-hc-primary-text">{t.mensaje}</p>
              ) : (
                <>
                  <Fila etiqueta="Cuota de IVA" valor={colones(t.cuotaIva)} />
                  <Fila etiqueta="Cuota de renta" valor={colones(t.cuotaRenta)} />
                  <Fila etiqueta="Total del trimestre" valor={colones(t.cuotaTotal)} />
                </>
              )}
            </div>
          ))}
          <p className="text-xs text-hc-n-600">
            Formulario: {d.rts.formulario || 'por confirmar (D-105 u otro)'} · vence en los primeros 15 días de enero, abril, julio y octubre.
          </p>
        </section>
      )}
      {d.iva && (
        <section className={`${TARJETA} flex flex-col gap-1`}>
          <div className="mb-1 flex flex-wrap items-center gap-2">
            <h2 className={TITULO}>IVA de {d.iva.periodo} (formulario 150)</h2>
            <EtiquetaVerificar />
          </div>
          <Fila etiqueta="Ventas gravadas" valor={colones(d.iva.ventasBase)} nota="Casilla a confirmar en el instructivo TRIBU-CR" />
          <Fila etiqueta="IVA cobrado" valor={colones(d.iva.ivaVentas)} nota="Casilla a confirmar en el instructivo TRIBU-CR" />
          <Fila etiqueta="Compras con crédito (base sin IVA)" valor={colones(d.iva.comprasConCredito)} />
          <Fila etiqueta="Compras sin crédito" valor={colones(d.iva.comprasSinCredito)} />
          <Fila etiqueta="Crédito de IVA" valor={colones(d.iva.ivaAcreditable)} nota="Casilla a confirmar en el instructivo TRIBU-CR" />
          <Fila etiqueta="IVA a pagar" valor={colones(d.iva.ivaAPagar)} nota="Casilla a confirmar en el instructivo TRIBU-CR" />
          {d.iva.saldoAFavor > 0 && <Fila etiqueta="Saldo a favor" valor={colones(d.iva.saldoAFavor)} />}
          <Fila
            etiqueta={`Recargo del ${String(d.iva.recargoPct).replace('.', ',')} % cobrado`}
            valor={d.iva.recargoCobrado == null ? 'Sin registro todavía' : colones(d.iva.recargoCobrado)}
            nota={d.iva.recargoCubreIvaPct == null ? undefined : `Cubre el ${d.iva.recargoCubreIvaPct} % del IVA a pagar`}
          />
        </section>
      )}
      <section className={`${TARJETA} flex flex-col gap-3`}>
        <div className="flex flex-wrap items-center gap-2">
          <h2 className={TITULO}>Renta {r.periodoDesde} a {r.periodoHasta}</h2>
          <EtiquetaVerificar />
        </div>
        <BarraProgreso
          pct={r.progreso.pct}
          etiqueta={`Ingresos brutos del período ${colones(r.ingresosBrutosAnio)} de ${colones(r.umbral)}`}
          superado={r.progreso.superado}
        />
        <p className="text-xs text-hc-n-600">
          Persona {r.tipoPersona === 'FISICA' ? 'física' : 'jurídica'} · período {r.periodoFiscal === 'ENE_DIC' ? 'enero a diciembre' : 'octubre a setiembre'} · Decreto 45333-H
        </p>
        <ul className="grid gap-1 text-sm">
          {r.tramosDetalle.map((t, i) => (
            <li key={`${t.hasta ?? 'max'}-${i}`} className="flex justify-between rounded-[10px] bg-hc-n-50 px-3 py-1.5 tabular-nums">
              <span>{t.hasta == null ? 'Exceso' : `Hasta ${colones(t.hasta)}`}</span>
              <span className="font-semibold">{t.tasaPct} %</span>
            </li>
          ))}
        </ul>
        {r.superaUmbral && (
          <p className="rounded-[10px] bg-hc-danger-bg px-2.5 py-1.5 text-sm font-semibold text-hc-primary-text">
            Los ingresos brutos superan el umbral: aplica la tarifa de {r.tasaSobreUmbralPct} %.
          </p>
        )}
      </section>
    </div>
  )
}

/** Pestaña de borradores: formulario 150 (tradicional) o declaración trimestral del RTS. Nunca presenta nada. */
export function ContadorBorrador({ regimen }: { regimen: string }) {
  const [b, setB] = useState<Borrador | null>(null)
  const [error, setError] = useState(false)
  const tradicional = regimen === 'TRADICIONAL'

  useEffect(() => {
    const pedido = tradicional ? contadorService.borradorIva() : contadorService.borradorRts()
    pedido.then((r) => setB(datos<Borrador>(r))).catch((err: unknown) => { console.error(err); setError(true) })
  }, [tradicional])

  if (error) return <Aviso>No se pudo armar el borrador.</Aviso>
  if (!b) return <Carga />
  return (
    <section className={`${TARJETA} flex flex-col gap-3`}>
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h2 className={TITULO}>
          {b.tipo === 'IVA_150' ? `Borrador del formulario 150 · ${b.periodo}` : `Borrador de la declaración del RTS · ${b.periodo}`}
        </h2>
        <BotonCopiar texto={textoBorrador(b.cajas)} etiqueta="Copiar todo" />
      </div>
      {b.formulario && <p className="text-sm text-hc-n-600">Formulario: {b.formulario} <EtiquetaVerificar /></p>}
      {b.mensaje && <p className="rounded-[10px] bg-hc-danger-bg px-2.5 py-1.5 text-sm font-semibold text-hc-primary-text">{b.mensaje}</p>}
      <ul className="flex flex-col">
        {b.cajas.map((c) => (
          <li key={c.id} className="flex flex-wrap items-center justify-between gap-2 border-t border-hc-n-200 py-2.5 first:border-t-0">
            <span className="text-sm text-hc-n-900">
              {c.etiqueta}
              <span className="block text-xs text-hc-n-600">{c.nota}</span>
            </span>
            <span className="flex items-center gap-2">
              <span className="font-semibold tabular-nums">{colones(c.valor)}</span>
              {c.valor != null && <BotonCopiar texto={String(c.valor)} />}
            </span>
          </li>
        ))}
      </ul>
      {b.avisos.map((a) => <p key={a} className="text-xs text-hc-n-600">{a}</p>)}
    </section>
  )
}
