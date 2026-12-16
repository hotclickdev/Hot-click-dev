import { useState } from 'react'
import { Campo } from './ui'
import { formatearIban, normalizarIban, type TipoMetodoCobro } from './metodosCobroDatos'

type Props = Readonly<{
  tipo: TipoMetodoCobro
  value: string
  onChange: (valor: string) => void
}>

/**
 * El IBAN se escribe a la vista y en grupos de 4, para revisar que no haya errores.
 * Una vez guardado, la lista solo muestra una versión tapada.
 */
export default function CampoDatoCobro({ tipo, value, onChange }: Props) {
  const [visible, setVisible] = useState(false)
  if (tipo === 'iban') {
    return (
      <div>
        <Campo
          etiqueta={etiquetaDato(tipo)}
          value={formatearIban(value)}
          onChange={(v) => onChange(normalizarIban(v))}
          placeholder={placeholderDato(tipo)}
          type="text"
        />
        <p className="mt-1 text-[12px] text-hc-muted">
          Revisá cada número: al guardar, la lista solo muestra una parte (CR21 **** 4521).
        </p>
      </div>
    )
  }
  return (
    <div>
      <Campo
        etiqueta={etiquetaDato(tipo)}
        value={value}
        onChange={onChange}
        placeholder={placeholderDato(tipo)}
        type={visible ? 'text' : 'password'}
      />
      <button
        type="button"
        onClick={() => setVisible((v) => !v)}
        className="mt-1 text-[12px] font-medium text-[var(--hc-info)]"
      >
        {visible ? 'Ocultar dato' : 'Mostrar dato'}
      </button>
      <p className="mt-1 text-[12px] text-hc-muted">
        El número queda oculto. En el siguiente paso ves una máscara (••••-0000).
      </p>
    </div>
  )
}

function etiquetaDato(tipo: TipoMetodoCobro): string {
  if (tipo === 'sinpe') return 'Número SINPE'
  if (tipo === 'iban') return 'IBAN'
  return 'Número de tarjeta (referencia)'
}

function placeholderDato(tipo: TipoMetodoCobro): string {
  if (tipo === 'sinpe') return '0000-0001'
  if (tipo === 'iban') return 'CR21 0000 0000 0000 0000 00'
  return '•••• 4412'
}
