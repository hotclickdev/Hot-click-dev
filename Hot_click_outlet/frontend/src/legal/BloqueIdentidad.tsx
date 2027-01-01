import type { ReactNode } from 'react'
import { IDENTIDAD_COMERCIANTE } from '@/legal/identidadComerciante'
import { useTitularLegal } from '@/legal/useTitularLegal'

type Props = {
  /** Cómo empieza la frase de identificación. */
  sujeto?: string
  /** Párrafo que sigue a los canales de contacto. */
  pie?: ReactNode
}

/**
 * Datos públicos del titular, compartidos por privacidad, términos y devoluciones.
 * Nombre, cédula y domicilio llegan de GET /api/legal/titular; sin ellos se muestra «HotClick», sin inventar nada.
 */
export default function BloqueIdentidad({
  sujeto = 'El titular de la Plataforma',
  pie = 'Los reclamos y las solicitudes sobre datos personales se reciben en el correo y el canal de soporte de esta sección.',
}: Props) {
  const id = IDENTIDAD_COMERCIANTE
  const { nombre, cedula, domicilio } = useTitularLegal()
  return (
    <>
      <p>
        {sujeto} es <strong>{nombre || id.nombreComercial}</strong>
        {cedula && <>, cédula <strong>{cedula}</strong></>}
        {domicilio && <>, con domicilio en <strong>{domicilio}</strong></>}
        {nombre && nombre !== id.nombreComercial
          ? <>. Opera con el nombre comercial <strong>{id.nombreComercial}</strong> en el sitio </>
          : <>, que opera en el sitio </>}
        <a href={id.sitio} style={{ color: 'var(--hc-accent)' }}>{id.dominio}</a>.
      </p>
      <ul>
        <li>
          Correo:{' '}
          <a href={`mailto:${id.correo}`} style={{ color: 'var(--hc-accent)' }}>{id.correo}</a>
        </li>
        {id.telefono && id.telefonoWa && (
          <li>
            Teléfono y WhatsApp de soporte:{' '}
            <a href={`https://wa.me/${id.telefonoWa}`} style={{ color: 'var(--hc-accent)' }} target="_blank" rel="noopener noreferrer">
              {id.telefono}
            </a>
          </li>
        )}
      </ul>
      <p>{pie}</p>
    </>
  )
}
