const trazo = {
  fill: 'none',
  stroke: 'currentColor',
  strokeWidth: 1.8,
  strokeLinecap: 'round' as const,
  strokeLinejoin: 'round' as const,
  viewBox: '0 0 24 24',
  'aria-hidden': true,
}

/** Íconos de la consola. Trazo simple, currentColor, como los del manual Figma. */
export function IconoDominio({ id, className = 'size-5' }: { id: string; className?: string }) {
  if (id === 'inicio') {
    return (
      <svg className={className} {...trazo}>
        <path d="M4 11.5 12 4l8 7.5" />
        <path d="M7 10.5V20h10v-9.5" />
      </svg>
    )
  }
  if (id === 'negocios') {
    return (
      <svg className={className} {...trazo}>
        <path d="M4 20V9l8-5 8 5v11" />
        <path d="M9 20v-6h6v6" />
      </svg>
    )
  }
  if (id === 'moderacion') {
    return (
      <svg className={className} {...trazo}>
        <path d="M8 4h8l1 3H7l1-3z" />
        <path d="M6 7h12v11a2 2 0 0 1-2 2H8a2 2 0 0 1-2-2V7z" />
        <path d="m9 13 2 2 4-4" />
      </svg>
    )
  }
  if (id === 'dinero') {
    return (
      <svg className={className} {...trazo}>
        <rect x="3" y="6" width="18" height="12" rx="2" />
        <path d="M3 10h18" />
      </svg>
    )
  }
  if (id === 'operacion') {
    return (
      <svg className={className} {...trazo}>
        <path d="M14.5 6.5 17 4l3 3-2.5 2.5" />
        <path d="m13 8-8 8v3h3l8-8" />
      </svg>
    )
  }
  if (id === 'seguridad') {
    return (
      <svg className={className} {...trazo}>
        <path d="M12 3 5 6v6c0 4.5 3 7 7 8 4-1 7-3.5 7-8V6l-7-3z" />
      </svg>
    )
  }
  if (id === 'ia') {
    return (
      <svg className={className} {...trazo}>
        <circle cx="12" cy="12" r="3" />
        <path d="M12 3v2M12 19v2M3 12h2M19 12h2M5.6 5.6l1.4 1.4M17 17l1.4 1.4M18.4 5.6 17 7M7 17l-1.4 1.4" />
      </svg>
    )
  }
  if (id === 'contador') {
    return (
      <svg className={className} {...trazo}>
        <rect x="5" y="3" width="14" height="18" rx="2" />
        <path d="M8 7h8M8 12h2M14 12h2M8 16h2M14 16h2" />
      </svg>
    )
  }
  if (id === 'reglas') {
    return (
      <svg className={className} {...trazo}>
        <circle cx="12" cy="12" r="3" />
        <path d="M12 3v2.2M12 18.8V21M3 12h2.2M18.8 12H21" />
      </svg>
    )
  }
  if (id === 'pedidos') {
    return (
      <svg className={className} {...trazo}>
        <path d="M6 8h12l-1 12H7L6 8z" />
        <path d="M9 8V6a3 3 0 0 1 6 0v2" />
      </svg>
    )
  }
  if (id === 'facturas') {
    return (
      <svg className={className} {...trazo}>
        <path d="M7 3h7l4 4v14H7V3z" />
        <path d="M14 3v4h4M10 12h5M10 16h5" />
      </svg>
    )
  }
  if (id === 'crm') {
    return (
      <svg className={className} {...trazo}>
        <circle cx="9" cy="9" r="3" />
        <path d="M3.5 19a5.5 5.5 0 0 1 11 0" />
        <path d="M16 6.5a2.5 2.5 0 0 1 0 5M17.5 19a4.5 4.5 0 0 0-2.2-3.9" />
      </svg>
    )
  }
  if (id === 'control') {
    return (
      <svg className={className} {...trazo}>
        <path d="M4 19V5M4 19h16" />
        <path d="m8 15 3-4 3 2 5-6" />
      </svg>
    )
  }
  if (id === 'paquetes') {
    return (
      <svg className={className} {...trazo}>
        <path d="M12 3 4 7v10l8 4 8-4V7z" />
        <path d="m4 7 8 4 8-4M12 11v10" />
      </svg>
    )
  }
  if (id === 'campo') {
    return (
      <svg className={className} {...trazo}>
        <path d="M3 7h11v9H3zM14 10h4l3 3v3h-7" />
        <circle cx="7" cy="17.5" r="1.5" />
        <circle cx="17" cy="17.5" r="1.5" />
      </svg>
    )
  }
  return (
    <svg className={className} {...trazo}>
      <path d="M5 7h14M5 12h14M5 17h14" />
    </svg>
  )
}
