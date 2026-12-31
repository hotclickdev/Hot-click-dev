import assert from 'node:assert/strict';
import { describe, it } from 'node:test';
import { readFileSync } from 'node:fs';

const compose = readFileSync(new URL('../../Hot_click_outlet/docker-compose.prod.yml', import.meta.url), 'utf8');

describe('guardrails en docker-compose.prod.yml', () => {
  it('la URL de NVIDIA no queda vacía si falta en .env', () => {
    assert.ok(compose.includes('NVIDIA_BASE_URL: ${NVIDIA_BASE_URL:-https://integrate.api.nvidia.com/v1}'));
  });

  it('la llave de NVIDIA no bloquea el arranque de la app', () => {
    assert.ok(compose.includes('NVIDIA_API_KEY: ${NVIDIA_API_KEY:-}'));
  });
});
