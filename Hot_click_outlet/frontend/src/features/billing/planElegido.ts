/** Nombre legible del plan de pago que el negocio eligió al registrarse; null si no es un plan de pago. */
export function nombrePlanPagoElegido(planSolicitado: string | null | undefined): string | null {
  if (planSolicitado === 'PYME') return 'PyME'
  if (planSolicitado === 'NEGOCIO_PLUS') return 'Negocio Plus'
  return null
}

/**
 * Aviso para el negocio que se registró eligiendo un plan de pago y todavía no lo paga. Dice cuál plan eligió y
 * cuándo se activa, en vez de mostrar Emprendedor como si fuera el elegido. null si no aplica.
 */
export function textoPlanElegido(
  planSolicitado: string | null | undefined,
  estadoEmpresa: string | null | undefined,
): string | null {
  const nombre = nombrePlanPagoElegido(planSolicitado)
  if (!nombre) return null
  const cuando = estadoEmpresa === 'PENDIENTE_APROBACION'
    ? 'cuando aprobemos tu negocio y completes el pago'
    : 'cuando completes el pago'
  return `Plan elegido: ${nombre} — se activa ${cuando}.`
}
