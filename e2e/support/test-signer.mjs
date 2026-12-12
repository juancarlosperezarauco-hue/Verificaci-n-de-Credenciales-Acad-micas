import { randomUUID } from 'node:crypto';
import { execFileSync } from 'node:child_process';
import { mkdtemp, readFile, rm } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join, resolve, sep } from 'node:path';

// Ephemeral self-signed test material. Never use the owner's presentation/private keys in CI.
export async function testSigner() {
  const directory = await mkdtemp(join(tmpdir(), 'credential-signer-test-'));
  const password = randomUUID(), file = join(directory, 'test.pfx');
  try {
    const keytool = process.env.JAVA_HOME
      ? join(process.env.JAVA_HOME, 'bin', process.platform === 'win32' ? 'keytool.exe' : 'keytool')
      : 'keytool';
    execFileSync(keytool, [
      '-genkeypair', '-alias', 'presentation-test', '-keyalg', 'RSA', '-keysize', '3072',
      '-validity', '365', '-dname', 'CN=FIRMA FICTICIA DE PRESENTACION,O=DEMO,C=BO',
      '-ext', 'BC=ca:false', '-ext', 'KU=digitalSignature,nonRepudiation',
      '-keystore', file, '-storetype', 'PKCS12',
      '-storepass:env', 'CREDENTIAL_TEST_PFX_PASSWORD',
      '-keypass:env', 'CREDENTIAL_TEST_PFX_PASSWORD', '-noprompt',
    ], { env: { ...process.env, CREDENTIAL_TEST_PFX_PASSWORD: password }, stdio: 'pipe', timeout: 30_000 });
    return { password, buffer: await readFile(file) };
  } finally {
    if (!resolve(directory).startsWith(resolve(tmpdir()) + sep)) throw Error('Invalid temporary signing directory');
    await rm(directory, { recursive: true, force: true });
  }
}
