import assert from 'node:assert/strict';
import { describe, it } from 'node:test';
import { readFileSync } from 'node:fs';

const dockerfile = readFileSync(new URL('../../Hot_click_outlet/Dockerfile', import.meta.url), 'utf8');

describe('paquetes apk del Dockerfile', () => {
  it('no fija revisiones que Alpine retira del índice', () => {
    const lineas = dockerfile.split(/\r?\n/).filter((l) => l.startsWith('RUN apk add'));
    assert.ok(lineas.length > 0);
    for (const linea of lineas) assert.doesNotMatch(linea, /=[\d.]+-r\d+/);
  });
});
