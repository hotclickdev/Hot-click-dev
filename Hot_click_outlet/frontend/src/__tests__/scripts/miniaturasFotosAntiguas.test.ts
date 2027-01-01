// @vitest-environment node
import { spawnSync } from 'node:child_process'
import { chmodSync, existsSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { fileURLToPath } from 'node:url'
import { afterEach, beforeEach, describe, expect, it } from 'vitest'

/** El script contra un `aws` y un `magick` falsos: no toca ningún almacenamiento. */
const SCRIPT = fileURLToPath(new URL('../../../../../scripts/miniaturas-fotos-antiguas.sh', import.meta.url))

const AWS_FALSO = `#!/bin/sh
for ultimo; do :; done
case "$*" in
  *list-objects-v2*) cat "$FALSO_CLAVES" ;;
  *get-object*) echo x > "$ultimo" ;;
  *put-object*) echo "$*" >> "$FALSO_SUBIDAS"; [ "$FALSO_SUBIDA" = ok ] ;;
  *) exit 1 ;;
esac
`
const MAGICK_FALSO = `#!/bin/sh
for ultimo; do :; done
printf x > "\${ultimo#webp:}"
`

const foto = (n: number) => `productos/0a1b2c3d-1111-2222-3333-${String(n).padStart(12, '0')}.jpg`

describe.skipIf(process.platform === 'win32')('miniaturas-fotos-antiguas.sh', () => {
  let dir: string
  let subidas: string

  beforeEach(() => {
    dir = mkdtempSync(join(tmpdir(), 'miniaturas-'))
    subidas = join(dir, 'subidas')
    for (const [nombre, cuerpo] of [['aws', AWS_FALSO], ['magick', MAGICK_FALSO]] as const) {
      writeFileSync(join(dir, nombre), cuerpo)
      chmodSync(join(dir, nombre), 0o755)
    }
    writeFileSync(join(dir, 'claves'), Array.from({ length: 12 }, (_, i) => foto(i)).join('\t') + '\n')
  })

  afterEach(() => rmSync(dir, { recursive: true, force: true }))

  function correr(args: string[], env: Record<string, string> = {}) {
    return spawnSync('/bin/bash', [SCRIPT, ...args], {
      encoding: 'utf8',
      // Entorno cerrado: no hereda credenciales ni variables de quien corre la prueba.
      env: {
        PATH: `${dir}:/usr/bin:/bin`,
        AWS_S3_BUCKET: 'prueba',
        FALSO_CLAVES: join(dir, 'claves'),
        FALSO_SUBIDAS: subidas,
        FALSO_SUBIDA: 'ok',
        ...env,
      },
    })
  }

  const lineasSubidas = () => (existsSync(subidas) ? readFileSync(subidas, 'utf8').trim().split('\n') : [])

  it('sin --aplicar solo cuenta', () => {
    const r = correr([])
    expect(r.status).toBe(0)
    expect(r.stdout).toContain('Fotos sin miniatura: 12')
    expect(lineasSubidas()).toEqual([])
  })

  it('LIMITE frena las subidas y ACL=ninguna no manda --acl', () => {
    const r = correr(['--aplicar'], { LIMITE: '2', ACL: 'ninguna' })
    expect(r.status).toBe(0)
    expect(lineasSubidas()).toHaveLength(2)
    expect(lineasSubidas()[0]).not.toContain('--acl')
  })

  it('si las subidas fallan seguido, corta en vez de recorrer todas las fotos', () => {
    const r = correr(['--aplicar'], { FALSO_SUBIDA: 'falla', MAX_FALLOS: '3' })
    expect(r.status).toBe(1)
    expect(lineasSubidas()).toHaveLength(3)
  })
})
