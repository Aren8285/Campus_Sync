import { randomBytes } from 'node:crypto';
import { pathToFileURL } from 'node:url';
import { initializeApp } from 'firebase-admin/app';
import { getAuth } from 'firebase-admin/auth';
import { getFirestore, FieldValue } from 'firebase-admin/firestore';

const now = () => FieldValue.serverTimestamp();
class Denied extends Error {}
function check(ok, reason = 'This action is outside your admin permissions.') {
  if (!ok) throw new Denied(reason);
}
function validId(id) {
  return typeof id === 'string' && /^[a-zA-Z0-9_@.-]{1,128}$/.test(id) && !/^\.{1,2}$/.test(id);
}
function clean(value, max, optional = false) {
  check(typeof value === 'string' && value.length <= max && (optional || value.trim()), 'Check the form fields.');
  return value.trim();
}
export function authorize(actor, job, target) {
  check(actor?.role === 'admin' && validId(job.collegeId));
  const master = actor.adminScope === 'master';
  check(master || actor.collegeId === job.collegeId);
  if (['invite','board','notice'].includes(job.action)) return;
  check(validId(job.target) && job.actor !== job.target && target?.collegeId === job.collegeId);
  if (job.action === 'deleteAdmin') {
    check(master && target.role === 'admin' && target.adminScope !== 'master');
  } else {
    check(['edit','alumni','deleteStudent'].includes(job.action));
    check(target.role === 'student' || (target.role === 'alumni' && job.action !== 'alumni'));
  }
}

// Create a disabled Auth user first. Only enable it after the profile commit.
// The random password is discarded. Owners set their own via Forgot password.
async function prepare(auth, email) {
  check(/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email) && email.length <= 254, 'Check the email address.');
  return auth.createUser({ email, disabled: true, emailVerified: false,
    password: randomBytes(36).toString('base64url') + 'aA1!' });
}
function profile(tx, db, uid, collegeId, name, adminScope) {
  const username = 'admin_' + randomBytes(6).toString('hex');
  tx.create(db.collection('users').doc(uid), {
    role: 'admin', adminScope, name, username, collegeId, createdAt: now(),
    department: 'Administration', year: '', badges: [], karma: 0, bio: '', avatarUrl: ''
  });
  tx.create(db.collection('usernames').doc(username), {uid, name, searchName: name.toLowerCase(), collegeId});
}

// Owner-only entry point. No job may request master scope.
export async function bootstrap({db, auth}, email, name, collegeId, scope) {
  check(['master','college'].includes(scope) && validId(collegeId));
  check((await db.collection('colleges').doc(collegeId).get()).exists);
  const {uid} = await prepare(auth, email);
  await db.runTransaction(async tx => {
    if (scope === 'master') tx.create(db.doc('adminControl/master'), {uid});
    profile(tx, db, uid, collegeId, clean(name, 60), scope);
  });
  await auth.updateUser(uid, {disabled:false});
}

async function checkActor(tx, db, ref) {
  const job = (await tx.get(ref)).data();
  check(job?.status === 'pending' && Date.now() - job.createdAt.toMillis() < 300000,
    'Request expired. Please try again.');
  const actor = (await tx.get(db.collection('users').doc(job.actor))).data();
  check(actor?.role === 'admin');
  check(!(await tx.get(db.collection('adminRevocations').doc(job.actor))).exists);
  return {job, actor};
}

export async function processJob({db, auth}, ref) {
  // Run one worker per project. Pending documents are immutable to clients.
  let prepared;
  try {
    const initial = (await ref.get()).data();
    if (initial?.status !== 'pending') return;
    const account = await auth.getUser(initial.actor);
    check(!account.disabled && account.emailVerified);
    if (initial.action === 'invite') {
      await db.runTransaction(async tx => {
        const {actor, job} = await checkActor(tx, db, ref);
        authorize(actor, job);
        clean(job.first, 60);
        if (job.collegeId !== actor.collegeId) {
          const known = await tx.get(db.collection('colleges').doc(job.collegeId));
          if (!known.exists) check(!(await tx.get(db.collection('users').where('collegeId','==',job.collegeId).limit(1))).empty);
        }
      });
      prepared = await prepare(auth, initial.second.trim());
    }
    const result = await db.runTransaction(async tx => {
      const {actor, job} = await checkActor(tx, db, ref);
      const {action, collegeId, first, second, target} = job;
      const person = validId(target) ? db.collection('users').doc(target) : null;
      const user = person ? (await tx.get(person)).data() : null;
      authorize(actor, job, user);
      const createdAt = now();
      let status = 'done';
      switch (action) {
        case 'board':
          tx.create(db.collection('boards').doc(), {collegeId, name:clean(first,60),
            description:clean(second,300,true), moderatorIds:[], createdAt});
          break;
        case 'notice':
          tx.create(db.collection('notices').doc(), {collegeId, title:clean(first,120),
            body:clean(second,2000), authorId:job.actor, authorName:actor.name, pinned:false, createdAt});
          break;
        case 'invite':
          profile(tx, db, prepared.uid, collegeId, clean(first,60), 'college');
          status = 'enabling';
          break;
        case 'alumni':
          tx.update(person, {role:'alumni', alumniSince:createdAt});
          break;
        default: {
          const directory = validId(user.username) ? db.collection('usernames').doc(user.username) : null;
          const owned = directory && (await tx.get(directory)).get('uid') === target;
          if (action === 'edit') {
            const name = clean(first,60);
            tx.update(person, {name, department:clean(second,80,true)});
            if (owned) tx.update(directory, {name, searchName:name.toLowerCase(), collegeId});
          } else {
            tx.create(db.collection('adminRevocations').doc(target), {createdAt});
            if (owned) tx.delete(directory);
            tx.delete(person);
            status = 'deleting';
          }
        }
      }
      const uid = prepared?.uid ?? target;
      tx.update(ref, {status, target:uid, first:'', second:'', processedAt:createdAt});
      return {status, uid};
    });
    if (result.status !== 'done') await finishAuth(auth, ref, result.status, result.uid);
  } catch (error) {
    const message = error instanceof Denied ? error.message :
      error.code === 'auth/email-already-exists' ? 'Email already registered. Existing account unchanged.' :
      'Could not complete the request. Contact the master admin.';
    await db.runTransaction(async tx => {
      if ((await tx.get(ref)).get('status') === 'pending') {
        tx.update(ref,{status:'failed', message, first:'', second:'', processedAt:now()});
      }
    });
    console.error('Admin request', ref.id, error.code ?? message);
  }
}
async function finishAuth(auth, ref, status, uid) {
  if (status === 'enabling') await auth.updateUser(uid, {disabled:false});
  else if (status === 'deleting') {
    try { await auth.deleteUser(uid); }
    catch (e) { if (e.code !== 'auth/user-not-found') throw e; }
  } else return;
  await ref.update({status:'done'});
}

export function listen(services) {
  const {db, auth} = services;
  let work = Promise.resolve();
  return db.collection('adminJobs').where('status','in',['pending','enabling','deleting'])
    .onSnapshot(snapshot => {
      for (const change of snapshot.docChanges()) {
        if (change.type !== 'added') continue;
        const ref = change.doc.ref;
        work = work.then(async () => {
          const data = (await ref.get()).data();
          if (data.status === 'pending') await processJob(services,ref);
          else await finishAuth(auth,ref,data.status,data.target);
        }).catch(e => console.error('Admin worker',ref.id,e.code));
      }
      console.log('Admin worker listening');
    }, e => { console.error('Admin listener stopped',e.code); process.exit(1); });
}
if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  const app = initializeApp();
  listen({db:getFirestore(app), auth:getAuth(app)});
}
