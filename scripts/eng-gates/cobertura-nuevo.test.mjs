import assert from 'node:assert/strict';
import { test } from 'node:test';
import { leerJacoco, leerLcov, lineasNuevas, medir, resumen, resumenTotal, unirReportes } from './cobertura-nuevo.mjs';

test('el total cuenta todas las líneas del reporte unido', () => {
  const reporte = new Map([['A.java', new Map([[1, true], [2, false]])], ['B.java', new Map([[1, true]])]]);
  assert.match(resumenTotal(reporte, 'Java'), /66\.7 %\*\* \(2 de 3 líneas\)/);
  assert.match(resumenTotal(new Map(), 'Java'), /no tiene líneas medibles/);
});

test('suma las tandas: cubierta en cualquiera cuenta', () => {
  const a = new Map([['A.java', new Map([[1, true], [2, false]])]]);
  const b = new Map([['A.java', new Map([[1, false], [2, false], [3, true]])], ['B.java', new Map([[1, true]])]]);
  const unido = unirReportes([a, b]);
  assert.deepEqual(unido.get('A.java'), new Map([[1, true], [2, false], [3, true]]));
  assert.deepEqual(unido.get('B.java'), new Map([[1, true]]));
});

const DIFF = [
  '--- a/Hot_click_outlet/src/main/java/com/hotclick/A.java',
  '+++ b/Hot_click_outlet/src/main/java/com/hotclick/A.java',
  '@@ -3,0 +4,2 @@ class A {',
  '+x',
  '+y',
  '@@ -9 +11 @@',
  '+z',
  '--- a/borrado.java',
  '+++ /dev/null',
  '@@ -1,2 +0,0 @@',
].join('\n');

test('toma solo las líneas agregadas e ignora archivos borrados', () => {
  const nuevas = lineasNuevas(DIFF);
  assert.deepEqual([...nuevas.keys()], ['Hot_click_outlet/src/main/java/com/hotclick/A.java']);
  assert.deepEqual([...nuevas.values()][0], new Set([4, 5, 11]));
});

test('cruza el diff con JaCoCo', () => {
  const xml = '<report><package name="com/hotclick"><sourcefile name="A.java">'
    + '<line nr="4" mi="0" ci="3" mb="0" cb="0"/><line nr="5" mi="2" ci="0" mb="0" cb="0"/>'
    + '</sourcefile></package></report>';
  const r = medir(lineasNuevas(DIFF), leerJacoco(xml));
  assert.equal(r.total, 2);
  assert.equal(r.cubiertas, 1);
  assert.match(resumen(r, 'Java'), /50\.0 %.*solo aviso/);
});

test('lee lcov con rutas de Windows', () => {
  const reporte = leerLcov('SF:src\\utils\\a.ts\nDA:1,4\nDA:2,0\nend_of_record\n');
  assert.deepEqual(reporte.get('Hot_click_outlet/frontend/src/utils/a.ts'), new Map([[1, true], [2, false]]));
});

test('sin líneas medibles no divide por cero', () => {
  assert.match(resumen(medir(new Map(), new Map()), 'sitio'), /no tiene líneas medibles/);
});
