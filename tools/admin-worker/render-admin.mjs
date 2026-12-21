import {createServer} from 'node:http';
import {pathToFileURL} from 'node:url';
import {cert, initializeApp} from 'firebase-admin/app';
import {getAuth} from 'firebase-admin/auth';
import {getFirestore} from 'firebase-admin/firestore';
import {listen} from './admin.mjs';
import {getMessaging} from 'firebase-admin/messaging';
import {listenActivity} from './activity.mjs';

const projectId = 'campus-sync-rapid';

export function wakeServer() {
  // Render starts the process on inbound traffic. HTTP cannot submit jobs,
  // select accounts, read records or trigger an additional listener.
  return createServer((req, res) => {
    res.setHeader('Cache-Control', 'no-store');
    res.setHeader('X-Campus-Activity', '1');
    if (!['GET', 'HEAD'].includes(req.method)) return res.writeHead(405).end();
    if (req.url === '/healthz') return res.writeHead(200).end('ok');
    if (req.url === '/wake') return res.writeHead(204).end();
    res.writeHead(404).end();
  });
}

export function credentials(raw) {
  const key = JSON.parse(raw || '{}');
  if (key.type !== 'service_account' || key.project_id !== projectId ||
      !key.client_email?.endsWith('@' + projectId + '.iam.gserviceaccount.com') || !key.private_key) {
    throw new Error('Missing or mismatched worker identity');
  }
  return key;
}

async function start() {
  const credential = cert(credentials(process.env.FIREBASE_SERVICE_ACCOUNT));
  const app = initializeApp({projectId, credential});
  const db = getFirestore(app);
  const auth = getAuth(app);
  // Verify read access before taking over jobs. Never print user details.
  await Promise.all([db.collection('adminJobs').limit(1).get(), auth.listUsers(1)]);
  if (process.argv.includes('--check')) {
    console.log('Auth and Firestore read checks passed.');
    await db.terminate();
    return;
  }
  const stop = listen({db, auth});
  const stopActivity = listenActivity(db, getMessaging(app));
  const server = wakeServer();
  server.listen(Number(process.env.PORT || 10000), '0.0.0.0');
  process.once('SIGTERM', () => {
    stopActivity();
    stop();
    server.close();
    // Give an in-flight transaction time to finish before platform shutdown.
    setTimeout(() => process.exit(0), 20000).unref();
  });
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  start().catch(() => {
    console.error('Admin worker startup failed. Check service identity and project access.');
    process.exitCode = 1;
  });
}
