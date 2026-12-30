# Seguridad al desarrollar: secretos y hooks

Guía corta para que ninguna contraseña o clave llegue a GitHub.

## Instalar los hooks (una vez por clon)

```bash
# Windows (PowerShell)
powershell -ExecutionPolicy Bypass -File scripts/hooks/instalar.ps1

# Git Bash, macOS o Linux
sh scripts/hooks/instalar.sh
```

El instalador comprueba que gitleaks esté y ejecuta `git config core.hooksPath scripts/hooks`. Ese ajuste se
comparte entre todos los worktrees del clon. Una rama que todavía no tenga
`scripts/hooks/pre-push` corre solo los hooks que sí tenga.

Hace falta **gitleaks 8.30.1** (la versión de CI): <https://github.com/gitleaks/gitleaks/releases/tag/v8.30.1>.
Ponelo en el `PATH` o indicá su ruta en la variable `GITLEAKS_BIN`.

## Qué hace cada hook

| Hook | Qué revisa | Sin gitleaks |
|------|------------|--------------|
| `pre-commit` | Archivos `.env`, patrones conocidos y `gitleaks protect --staged` | Avisa y corre solo lo básico |
| `pre-push` | Bloquea el push directo a `master` y pasa gitleaks por los commits que se suben | Bloquea el push |

## Los hooks no se saltan

**`--no-verify` está prohibido en nuestro flujo**, tanto en `git commit` como en `git push`.
Si un hook bloquea, se arregla la causa. CI vuelve a revisar todo en el PR
(`.github/workflows/security.yml`).

## Si gitleaks encuentra algo

1. **Es un secreto real:** sacalo del cambio, ponelo en `.env` y avisá al dueño para
   rotarlo. Si ya se subió, rotarlo es obligatorio: borrarlo del código no alcanza.
2. **Es un falso positivo:** cambiá el texto del ejemplo. Si no se puede, pedí el visto
   bueno del dueño y agregá la huella exacta (`commit:archivo:regla:línea`) a
   `.gitleaksignore`, con un comentario que diga por qué.

No agregues carpetas completas a `.gitleaks.toml`. Una exclusión por carpeta fue lo que
ocultó una clave real dentro del frontend compilado.

## Reglas propias

Las reglas `hc-*` de `.gitleaks.toml` cubren lo que las reglas por defecto no ven:
contraseñas de aplicación de Gmail, conexiones a base de datos con clave, claves de
Google dentro de `${VAR:valor}`, JWT `service_role`, Aiven, PayPal, Stripe, SendGrid,
Resend, Anthropic, Voyage, DSN de Sentry y claves hexadecimales de 64 caracteres.
