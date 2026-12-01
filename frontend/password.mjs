import { sha3_224 } from '@noble/hashes/sha3.js';

const domain = new TextEncoder().encode('Tessera/password-prehash');
const encoder = new TextEncoder();

export function deriveClientHash(loginId, password) {
  if (typeof loginId !== 'string' || !/^[a-z0-9][a-z0-9-]{2,63}$/.test(loginId)) {
    throw new TypeError('Invalid login identifier');
  }
  if (typeof password !== 'string' || password.length > 256 || !password.isWellFormed()) {
    throw new TypeError('Invalid password input');
  }
  let length = 0;
  for (const character of password) {
    length++;
  }
  if (length < 12 || length > 128) {
    throw new TypeError('Invalid password length');
  }
  const login = encoder.encode(loginId);
  const secret = encoder.encode(password);
  const frame = new Uint8Array(domain.length + 2 + 8 + login.length + secret.length);
  let digest;
  try {
    frame.set(domain);
    frame[domain.length + 1] = 1;
    const view = new DataView(frame.buffer);
    const loginLengthOffset = domain.length + 2;
    view.setUint32(loginLengthOffset, login.length);
    frame.set(login, loginLengthOffset + 4);
    const secretLengthOffset = loginLengthOffset + 4 + login.length;
    view.setUint32(secretLengthOffset, secret.length);
    frame.set(secret, secretLengthOffset + 4);
    digest = sha3_224(frame);
    return Array.from(digest, byte => byte.toString(16).padStart(2, '0')).join('');
  } finally {
    secret.fill(0);
    frame.fill(0);
    digest?.fill(0);
  }
}

export function deriveFromPasswordField(loginId, field) {
  try {
    return deriveClientHash(loginId, field.value);
  } finally {
    field.value = '';
  }
}
