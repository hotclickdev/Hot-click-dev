import { IDENTIDAD_COMERCIANTE } from '@/legal/identidadComerciante'

/** Datos públicos del comerciante, compartidos por privacidad, términos y devoluciones. */
export default function BloqueIdentidad() {
  const id = IDENTIDAD_COMERCIANTE
  return (
    <>
      <p>
        Nombre comercial: <strong>{id.nombreComercial}</strong>. Sitio:{' '}
        <a href={id.sitio} style={{ color: 'var(--hc-accent)' }}>{id.dominio}</a>.
      </p>
      <ul>
        {id.telefono && id.telefonoWa && (
          <li>
            Teléfono y WhatsApp:{' '}
            <a href={`https://wa.me/${id.telefonoWa}`} style={{ color: 'var(--hc-accent)' }} target="_blank" rel="noopener noreferrer">
              {id.telefono}
            </a>
          </li>
        )}
        <li>
          Correo:{' '}
          <a href={`mailto:${id.correo}`} style={{ color: 'var(--hc-accent)' }}>{id.correo}</a>
        </li>
      </ul>
      <p>
        Los reclamos y las solicitudes sobre datos personales se reciben en el correo y el canal de soporte de esta sección.
      </p>
    </>
  )
}
