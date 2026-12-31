# Seguridad de HotClick

Las descripciones de las defensas (autenticación, permisos, límites, cabeceras,
respuesta a incidentes) no se publican en este repositorio. Pedíselas al dueño.

Aquí quedan los documentos que el CI lee o enlaza:

| Documento | Descripción |
|---|---|
| [dependency-scanning.md](./dependency-scanning.md) | Gate CI osv-scanner (Maven + pnpm): HIGH/CRITICAL, allowlist, cómo leer fallos |
| [amenazas-activas.md](./amenazas-activas.md) | Abusos de login, tenant, Stripe y copilot. El merge exige actualizarla si cambia ese código |
| [pentest.md](./pentest.md) | Registro de la pasada humana. `pendiente` no bloquea el merge; `vigente` exige fecha, alcance y altos en cero |
