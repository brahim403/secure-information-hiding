import assert from 'node:assert/strict';
import test from 'node:test';
import { deriveClientHash, deriveFromPasswordField } from './password.mjs';

test('matches the SHA3-224 v1 reference vectors and preserves Unicode', () => {
  assert.equal(deriveClientHash('buyer-1', 'Example:pass@2026!'), '888e741d8419928ad32523bbbfac5f82d5288b009fda58f424038947');
  assert.equal(deriveClientHash('buyer-1', 'Cafe\u0301 : \u{1F511} 123456'), '60f50d702ac7a4496f40ecb4ed3195b4beec0be901048db66d914326');
  assert.equal(deriveClientHash('buyer-1', 'Caf\u00e9 : \u{1F511} 123456'), '6b32fd819f7047ca9e1e027ce1dc920b7e34a66883473e8974921679');
});

test('rejects invalid inputs and clears the form field on both paths', () => {
  assert.throws(() => deriveClientHash('Buyer-1', 'Example:pass@2026!'), TypeError);
  assert.throws(() => deriveClientHash('buyer-1', 'x'.repeat(129)), TypeError);
  assert.throws(() => deriveClientHash('buyer-1', 'a'.repeat(12) + '\ud800'), TypeError);
  const field = { value: 'Example:pass@2026!' };
  assert.equal(deriveFromPasswordField('buyer-1', field).length, 56);
  assert.equal(field.value, '');
  field.value = 'short';
  assert.throws(() => deriveFromPasswordField('buyer-1', field), TypeError);
  assert.equal(field.value, '');
});
