// Run against a LOCAL emulator only; no npm dependencies or production credentials.
// java -jar <firestore-emulator.jar> --host 127.0.0.1 --port 8085 \
//   --project_id demo-campus-sync --rules firestore.rules
// node tools/test-firestore-rules.mjs
import assert from 'node:assert/strict';

const project = 'demo-campus-sync';
const database = `projects/${project}/databases/(default)`;
const base = `http://127.0.0.1:8085/v1/${database}/documents`;
const photo = 'data:image/jpeg;base64,AA==';
let passed = 0;
function token(uid, verified = true) {
  const now = Math.floor(Date.now() / 1000);
  const b64 = value => Buffer.from(JSON.stringify(value)).toString('base64url');
  return `${b64({ alg: 'none', typ: 'JWT' })}.${b64({
    sub: uid, user_id: uid, aud: project, iss: `https://securetoken.google.com/${project}`,
    iat: now, exp: now + 3600, auth_time: now,
    email: `${uid}@college.edu`, email_verified: verified,
    firebase: { sign_in_provider: 'password', identities: {} },
  })}.`;
}
function field(value) {
  if (value === null) return { nullValue: null };
  if (value instanceof Date) return { timestampValue: value.toISOString() };
  if (Array.isArray(value)) return { arrayValue: { values: value.map(field) } };
  if (typeof value === 'boolean') return { booleanValue: value };
  if (typeof value === 'number') return { integerValue: String(value) };
  if (typeof value === 'object') return { mapValue: { fields: Object.fromEntries(Object.entries(value).map(([key, item]) => [key, field(item)])) } };
  return { stringValue: value };
}
function write(path, data, { stamp = [], increment, patch = false, remove = false } = {}) {
  if (remove) return { delete: `${database}/documents/${path}` };
  const result = { update: {
    name: `${database}/documents/${path}`,
    fields: Object.fromEntries(Object.entries(data).map(([key, value]) => [key, field(value)])),
  } };
  if (patch) result.updateMask = { fieldPaths: Object.keys(data) };
  const transforms = stamp.map(fieldPath => ({ fieldPath, setToServerValue: 'REQUEST_TIME' }));
  if (increment) transforms.push({ fieldPath: increment[0], increment: field(increment[1]) });
  if (transforms.length) result.updateTransforms = transforms;
  return result;
}
async function commit(uid, writes, allowed = true, verified = true) {
  const response = await fetch(`${base}:commit`, {
    method: 'POST', headers: { Authorization: `Bearer ${uid === 'owner' ? 'owner' : token(uid, verified)}`, 'Content-Type': 'application/json' },
    body: JSON.stringify({ writes }),
  });
  const result = await response.json();
  assert.equal(response.ok, allowed, JSON.stringify(result));
  if (!allowed) assert.equal(response.status, 403, JSON.stringify(result));
  return result;
}
async function read(uid, path, status = 200) {
  const response = await fetch(`${base}/${path}`, { headers: { Authorization: `Bearer ${token(uid)}` } });
  assert.equal(response.status, status, await response.text());
}
async function registrationQuery(uid, filterUid, allowed = true) {
  const structuredQuery = {
    from: [{ collectionId: 'registrations', allDescendants: true }],
    orderBy: [{ field: { fieldPath: 'createdAt' }, direction: 'DESCENDING' }], limit: 50,
  };
  if (filterUid) structuredQuery.where = { fieldFilter: { field: { fieldPath: 'uid' }, op: 'EQUAL', value: field(filterUid) } };
  const response = await fetch(`${base}:runQuery`, {
    method: 'POST', headers: { Authorization: `Bearer ${token(uid)}`, 'Content-Type': 'application/json' },
    body: JSON.stringify({ structuredQuery }),
  });
  const result = await response.json();
  assert.equal(response.ok, allowed, JSON.stringify(result));
  if (allowed) {
    const docs = result.filter(row => row.document);
    assert.ok(docs.length > 0);
    assert.ok(docs.every(row => row.document.fields.uid.stringValue === uid));
  } else assert.equal(response.status, 403);
}
async function test(name, run) {
  await run(); passed++; console.log(`PASS ${name}`);
}
const student = uid => ({ name: uid, username: uid, collegeId: uid === 'outsider' ? 'other.edu' : 'college.edu', role: 'student', badges: [] });
const event = (overrides = {}) => ({
  collegeId: 'college.edu', collegeName: 'College', hostId: 'host', hostName: 'host',
  title: 'Test event', description: '', category: 'tech', bannerUrl: photo, venue: 'Hall',
  startsAt: new Date(Date.now() + 3600000), endsAt: new Date(Date.now() + 7200000),
  capacity: 1, registrationOpen: true, visibility: 'college', registeredCount: 0, ...overrides,
});
const registration = uid => ({ uid, name: uid, username: uid, collegeId: student(uid).collegeId, checkedIn: false, checkInCode: 'ABCDEF123456' });
const join = (id, uid) => [
  write(`events/${id}/registrations/${uid}`, registration(uid), { stamp: ['createdAt'] }),
  write(`events/${id}`, {}, { patch: true, increment: ['registeredCount', 1] }),
];
const listing = (overrides = {}) => ({
  collegeId: 'college.edu', sellerId: 'alice', sellerName: 'alice', sellerUsername: 'alice',
  title: 'Book', description: '', category: 'books', dealType: 'sell', price: 100, condition: 'good',
  imageUrls: [photo], pickupLocation: '', status: 'available', wishlistCount: 0, reportCount: 0,
  expiresAt: new Date(Date.now() + 60 * 86400000), ...overrides,
});

await fetch(`http://127.0.0.1:8085/emulator/v1/${database}/documents`, { method: 'DELETE' });
await commit('owner', ['host', 'alice', 'bob', 'outsider'].map(uid => write(`users/${uid}`, student(uid))));
await test('own missing registration can be read; other student cannot read it', async () => {
  await commit('owner', [write('events/enrollment', event())]);
  await read('alice', 'events/enrollment/registrations/alice', 404);
  await read('bob', 'events/enrollment/registrations/alice', 403);
});
await test('first enrollment atomically creates a ticket and increments count', () => commit('alice', join('enrollment', 'alice')));
await test('registration is private; host can read attendee ticket', async () => {
  await read('alice', 'events/enrollment/registrations/alice');
  await read('host', 'events/enrollment/registrations/alice');
  await read('bob', 'events/enrollment/registrations/alice', 403);
});
await test('full event refuses a second attendee', () => commit('bob', join('enrollment', 'bob'), false));
await test('student cannot alter the count without a registration write', () => commit('bob', [write('events/enrollment', {}, { patch: true, increment: ['registeredCount', -1] })], false));
await test('cancellation deletes ticket and decrements count atomically', () => commit('alice', [
  write('events/enrollment/registrations/alice', {}, { remove: true }),
  write('events/enrollment', {}, { patch: true, increment: ['registeredCount', -1] }),
]));
await test('cancelled attendee can enroll again', () => commit('alice', join('enrollment', 'alice')));
await test('concurrent registrations cannot exceed capacity', async () => {
  await commit('owner', [write('events/race', event())]);
  const results = await Promise.allSettled(['alice', 'bob'].map(uid => commit(uid, join('race', uid))));
  assert.equal(results.filter(r => r.status === 'fulfilled').length, 1);
  const response = await fetch(`${base}/events/race`, { headers: { Authorization: 'Bearer owner' } });
  assert.equal((await response.json()).fields.registeredCount.integerValue, '1');
});
await test('closed and ended events deny enrollment', async () => {
  await commit('owner', [write('events/closed', event({ registrationOpen: false })), write('events/ended', event({ endsAt: new Date(Date.now() - 1000) }))]);
  await commit('alice', join('closed', 'alice'), false);
  await commit('alice', join('ended', 'alice'), false);
});
await test('college events exclude outsiders; public events admit them', async () => {
  await commit('owner', [write('events/private', event()), write('events/public', event({ visibility: 'public' }))]);
  await commit('outsider', join('private', 'outsider'), false);
  await commit('outsider', join('public', 'outsider'));
});
await test('own missing seller stats can be read', () => read('alice', 'sellerStats/alice', 404));
await test('first listing and empty seller stats are accepted together', () => commit('alice', [
  write('listings/first', listing(), { stamp: ['createdAt'] }),
  write('sellerStats/alice', { collegeId: 'college.edu', ratingSum: 0, ratingCount: 0 }),
]));
await test('four maximum-size compressed photos fit a marketplace listing', () => commit('alice', [write('listings/four', listing({ imageUrls: Array(4).fill('data:image/jpeg;base64,' + 'A'.repeat(192000)) }), { stamp: ['createdAt'] })]));
await test('listing rejects invalid photos, excess photos, and invalid sale price', async () => {
  for (const overrides of [ { imageUrls: ['data:image/jpeg;base64,???'] }, { imageUrls: [photo.repeat(10000)] }, { imageUrls: Array(5).fill(photo) }, { price: 0 } ]) {
    await commit('alice', [write('listings/invalid', listing(overrides), { stamp: ['createdAt'] })], false);
  }
});
await test('free listing accepts zero price and remains private to its college', async () => {
  await commit('alice', [write('listings/free', listing({ dealType: 'free', price: 0 }), { stamp: ['createdAt'] })]);
  await read('outsider', 'listings/free', 403);
});
await test('unverified users cannot post marketplace listings', () => commit('alice', [write('listings/unverified', listing(), { stamp: ['createdAt'] })], false, false));
const basicBoards = [
  ['general', 'General', 'Introductions, questions, and campus conversations.'],
  ['study', 'Study Help', 'Ask for help, share study tips, and find study partners.'],
  ['campus', 'Campus Life', 'Clubs, activities, and everyday life on campus.'],
];
await test('starter boards can be read before creation and initialized by a student', async () => {
  for (const [slug] of basicBoards) await read('alice', `boards/college.edu_${slug}`, 404);
  await commit('alice', basicBoards.map(([slug, name, description]) => write(`boards/college.edu_${slug}`, { collegeId: 'college.edu', name, description, moderatorIds: [] }, { stamp: ['createdAt'] })));
});
await test('students cannot rename boards, assign moderators, or cross college boundaries', async () => {
  await commit('alice', [write('boards/college.edu_general', { name: 'Changed' }, { patch: true })], false);
  await commit('alice', [write('boards/college.edu_general', { moderatorIds: ['alice'] }, { patch: true })], false);
  await read('outsider', 'boards/college.edu_general', 403);
});
await test('basic named threads can be posted', () => commit('alice', [write('boards/college.edu_general/threads/hello', {
  boardId: 'college.edu_general', collegeId: 'college.edu', authorId: 'alice', authorName: 'alice', title: 'Hello campus', body: 'First thread',
  score: 0, upvotedBy: [], downvotedBy: [], commentCount: 0, pinned: false, isAnonymous: false, reportCount: 0,
}, { stamp: ['createdAt'] })]));
await test('event banners, stories, and posts accept compressed photos', async () => {
  await commit('host', [write('events/uploaded', event(), { stamp: ['createdAt'] })]);
  await commit('alice', [write('stories/uploaded', {
    authorId: 'alice', authorName: 'alice', authorUsername: 'alice', collegeId: 'college.edu', type: 'image', text: '', imageUrl: photo,
    expiresAt: new Date(Date.now() + 86400000), seenBy: [],
  }, { stamp: ['createdAt'] })]);
  await commit('alice', [write('posts/uploaded', {
    authorId: 'alice', authorName: 'alice', authorUsername: 'alice', collegeId: 'college.edu', text: '', imageUrls: [photo],
    likeCount: 0, likedBy: [], commentCount: 0,
  }, { stamp: ['createdAt'] })]);
});
await test('board comments and replies can be posted with their counters', async () => {
  const thread = 'boards/college.edu_general/threads/hello';
  const comment = { authorId: 'bob', authorName: 'bob', body: 'Welcome!', parentId: null, depth: 0, score: 0, upvotedBy: [], downvotedBy: [], isAnonymous: false, reportCount: 0 };
  await commit('bob', [write(`${thread}/comments/welcome`, comment, { stamp: ['createdAt'] }), write(thread, {}, { patch: true, increment: ['commentCount', 1] })]);
  await commit('bob', [write(`${thread}/comments/reply`, { ...comment, parentId: 'welcome', depth: 1 }, { stamp: ['createdAt'] }), write(thread, {}, { patch: true, increment: ['commentCount', 1] })]);
  await read('alice', `${thread}/comments/reply`);
  await read('outsider', `${thread}/comments/reply`, 403);
});
await test('doubts and answers accept phone photos', async () => {
  await commit('alice', [write('doubts/photos', {
    collegeId: 'college.edu', authorId: 'alice', authorName: 'alice', title: 'Circuit question', body: 'How does this work?',
    subject: 'Electronics', department: '', semester: 1, imageUrls: [photo, photo, photo], status: 'open', answerCount: 0, upvotedBy: [], score: 0, reportCount: 0,
  }, { stamp: ['createdAt'] })]);
  await commit('bob', [write('doubts/photos/answers/answer', {
    authorId: 'bob', authorName: 'bob', body: 'Here is a diagram.', imageUrls: [photo, photo], upvotedBy: [], score: 0, accepted: false,
  }, { stamp: ['createdAt'] }), write('doubts/photos', {}, { patch: true, increment: ['answerCount', 1] })]);
});
await test('existing listings can replace and remove photos without changing seller ratings', async () => {
  await commit('alice', [write('listings/first', { imageUrls: [photo, 'https://example.com/book.jpg'] }, { patch: true })]);
  await commit('alice', [write('listings/first', { imageUrls: [] }, { patch: true })]);
  await commit('alice', [write('sellerStats/alice', { ratingSum: 0, ratingCount: 0 }, { patch: true })], false);
});
await test('Going tab can query own registrations across events', () => registrationQuery('alice', 'alice'));
await test('registration queries cannot expose other students tickets', async () => {
  await registrationQuery('bob', 'alice', false);
  await registrationQuery('bob', null, false);
});
await test('sharing posts and events uses existing private chat messages', async () => {
  await commit('owner', [write('chats/sharing', {
    type: 'direct', title: '', members: ['alice', 'bob'], memberNames: {alice: 'alice', bob: 'bob'},
    admins: [], createdBy: 'alice', status: 'accepted', requestedBy: '', readAt: {}, mutedBy: [],
  }, {stamp: ['createdAt', 'lastMessageAt']})]);
  for (const type of ['post', 'event']) {
    await commit('alice', [write(`chats/sharing/messages/${type}`, {
      senderId: 'alice', senderName: 'alice', type: 'image', imageUrl: photo,
      text: `Campus Sync ${type}\nCampus update\n\ncampussync://${type}/uploaded`,
    }, {stamp: ['createdAt']})]);
    await read('bob', `chats/sharing/messages/${type}`);
    await read('outsider', `chats/sharing/messages/${type}`, 403);
  }
});
await test('liker profiles are readable only inside the viewers college', async () => {
  await read('alice', 'users/alice');
  await read('alice', 'users/bob');
  await read('alice', 'users/outsider', 403);
  await read('alice', 'users/deleted-student', 403);
});
await test('recipient username lookup remains scoped to the viewers college', async () => {
  const response = await fetch(`${base}:runQuery`, {
    method: 'POST', headers: {Authorization: `Bearer ${token('alice')}`, 'Content-Type': 'application/json'},
    body: JSON.stringify({structuredQuery: {
      from: [{collectionId: 'users'}], where: {compositeFilter: {op: 'AND', filters: [
        {fieldFilter: {field: {fieldPath: 'collegeId'}, op: 'EQUAL', value: field('college.edu')}},
        {fieldFilter: {field: {fieldPath: 'username'}, op: 'EQUAL', value: field('bob')}},
      ]}}, limit: 1,
    }}),
  });
  const result = await response.json(); assert.equal(response.ok, true, JSON.stringify(result));
  assert.equal(result.find(row => row.document)?.document.fields.username.stringValue, 'bob');
});
await test('only hosts and same-college admins can manage another user’s event', async () => {
  await commit('owner', [
    write('users/campus-admin', { ...student('alice'), role: 'admin' }),
    write('users/other-admin', { ...student('outsider'), role: 'admin' }),
    write('events/admin-test', event({ visibility: 'public' })),
  ]);
  const rename = write('events/admin-test', { title: 'Updated campus event' }, { patch: true });
  const remove = write('events/admin-test', {}, { remove: true });
  await commit('alice', [rename], false);
  await commit('other-admin', [rename], false);
  await commit('other-admin', [remove], false);
  await commit('campus-admin', [rename]);
  await commit('campus-admin', [write('events/admin-test', { hostId: 'campus-admin' }, { patch: true })], false);
  await commit('campus-admin', [write('events/admin-test', { registrationOpen: false }, { patch: true })], false);
  await commit('host', [rename]);
  await commit('campus-admin', [remove]);
});
await test('campus admins can delete campus content but cannot delete other campuses’ content or student profiles', async () => {
  for (const [collection, ownerKey] of [
    ['posts', 'authorId'], ['resources', 'authorId'], ['doubts', 'authorId'],
    ['listings', 'sellerId'], ['stories', 'authorId'], ['notices', 'authorId'],
  ]) {
    const path = `${collection}/admin-content-test`;
    await commit('owner', [write(path, { collegeId: 'college.edu', [ownerKey]: 'alice' })]);
    const deletion = write(path, {}, { remove: true });
    await commit('bob', [deletion], false);
    await commit('other-admin', [deletion], false);
    await commit('campus-admin', [deletion]);
  }
  await commit('campus-admin', [write('users/alice', {}, { remove: true })], false);
});
await test('only the appointed campus account manager can remove a peer admin role', async () => {
  await commit('owner', [
    write('users/manager', { ...student('manager'), role: 'admin' }),
    write('users/peer-admin', { ...student('peer-admin'), role: 'admin' }),
    write('users/foreign-admin', { ...student('outsider'), role: 'admin' }),
    write('adminManagers/college.edu', { uid: 'manager' }),
  ]);
  const demote = id => write(`users/${id}`, { role: 'student' }, { patch: true });
  await commit('peer-admin', [demote('campus-admin')], false);
  await commit('manager', [demote('manager')], false);
  await commit('manager', [demote('foreign-admin')], false);
  await commit('manager', [write('users/peer-admin', { role: 'student', name: 'Changed' }, { patch: true })], false);
  await commit('peer-admin', [write('adminManagers/college.edu', { uid: 'peer-admin' })], false);
  await commit('manager', [demote('peer-admin')]);
  await commit('peer-admin', [write('users/peer-admin', { role: 'admin' }, { patch: true })], false);
});
console.log(`\n${passed} rule regression checks passed.`);
