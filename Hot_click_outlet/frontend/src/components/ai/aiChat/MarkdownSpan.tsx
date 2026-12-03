import { Fragment, type ReactNode } from 'react'
import { partirEnlaces } from './enlacesChat'

/** Una línea con los enlaces permitidos (hotclick.lat y wa.me) como enlaces tocables. */
function lineaConEnlaces(line: string, clave: string): ReactNode[] {
  return partirEnlaces(line).map((t, k) =>
    t.tipo === 'texto'
      ? t.texto
      : (
        <a
          key={`${clave}-${k}`}
          href={t.href}
          {...(t.externo ? { target: '_blank', rel: 'noopener noreferrer' } : {})}
          className="underline font-semibold break-all"
        >
          {t.texto}
        </a>
      ),
  )
}

export function MarkdownSpan({ text }: { text: string }) {
  const segments = text.split(/(\*\*[^*\n]+\*\*)/g)
  return (
    <Fragment>
      {segments.flatMap((seg, i) => {
        if (seg.startsWith('**') && seg.endsWith('**')) {
          return [<strong key={i} style={{ fontWeight: 700 }}>{seg.slice(2, -2)}</strong>]
        }
        return seg.split('\n').flatMap((line, j, arr) => {
          const partes = lineaConEnlaces(line, `${i}-${j}`)
          return j < arr.length - 1 ? [...partes, <br key={`${i}-${j}`} />] : partes
        })
      })}
    </Fragment>
  )
}
