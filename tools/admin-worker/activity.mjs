import {createHash} from 'node:crypto';
import {FieldValue} from 'firebase-admin/firestore';

const id = value => typeof value === 'string' && /^[A-Za-z0-9_-]{1,256}$/.test(value);
const sources = {
  storyLike: /^stories\/[^/]+\/likes\/[^/]+$/,
  like: /^posts\/[^/]+$/,
  comment: /^posts\/[^/]+\/comments\/[^/]+$/,
  message: /^chats\/[^/]+\/messages\/[^/]+$/,
  follow: /^follows\/[^/]+$/,
  answer: /^doubts\/[^/]+\/answers\/[^/]+$/,
  reply: /^boards\/[^/]+\/threads\/[^/]+\/comments\/[^/]+$/,
  vote: /^(?:resources\/[^/]+|doubts\/[^/]+(?:\/answers\/[^/]+)?|boards\/[^/]+\/threads\/[^/]+(?:\/comments\/[^/]+)?)$/
};

// A client supplies only a reference. Derive the recipient and copy from stored facts.
export async function resolveActivity({actor, kind, path}, read) {
  if (!id(actor) || !Object.hasOwn(sources, kind) || typeof path !== 'string' ||
      !sources[kind].test(path) || !path.split('/').every(id)) return;
  const source = await read(path);
  if (!source || source.isAnonymous) return;
  const parts = path.split('/');
  const [collection, target] = parts;
  const parent = parts.slice(0,-2).join('/');
  const single = (recipient, text) => ({recipients:[recipient], text});
  if (collection === 'boards') {
    const board = await read('boards/'+target);
    if (!board || board.archived) return;
  }
  switch(kind) {
    case 'storyLike': {
      if (parts[3] !== actor) return;
      const story = await read(parent);
      if (story?.expiresAt?.toMillis() > Date.now() && story.seenBy?.includes(actor))
        return single(story.authorId,'liked your story');
      break;
    }
    case 'like':
      if (Array.isArray(source.likedBy) && source.likedBy.includes(actor)) return single(source.authorId,'liked your post');
      break;
    case 'vote':
      if (Array.isArray(source.upvotedBy) && source.upvotedBy.includes(actor)) {
        const what = {resources:'resource',doubts:'question',answers:'answer',threads:'thread',comments:'comment'};
        return single(source.authorId,'upvoted your '+what[parts.at(-2)]);
      }
      break;
    case 'answer':
    case 'reply':
    case 'comment': {
      if (source.authorId !== actor) return;
      const original = await read(parent);
      if (!original) return;
      const answer = kind === 'answer';
      const reply = !answer && id(source.parentId) ? await read(parent+'/comments/'+source.parentId) : null;
      return {recipients:[original.authorId,reply?.authorId].filter(id), text:answer ? 'answered your question' :
        kind === 'reply' ? 'commented in your discussion' : 'commented on your post', replyTo:reply?.authorId};
    }
    case 'message': {
      const chat = await read('chats/'+target);
      if (source.senderId !== actor || !Array.isArray(chat?.members) || !chat.members.includes(actor)) return;
      return {recipients:chat.members.filter(uid => !(chat.mutedBy || []).includes(uid)),
        text:source.imageUrl ? 'sent a photo' : 'sent a message'};
    }
    case 'follow':
      if (source.followerId === actor && target === actor+'_'+source.followeeId)
        return single(source.followeeId,'started following you');
  }
}

export async function deliver(db, messaging, job) {
  const data = job.data();
  const {actor, path, kind} = data;
  const read = async key => (await db.doc(key).get()).data();
  const event = await resolveActivity(data, read);
  if (!event) return;
  const user = await read('users/'+actor);
  if (!user) return;
  const name = String(user.name || 'A student').trim().slice(0,80);
  const key = createHash('sha256').update(JSON.stringify([actor,kind,path])).digest('hex');
  for (const uid of new Set(event.recipients)) {
    if (!id(uid) || uid === actor) continue;
    const [a,b] = await db.getAll(db.doc('blocks/'+uid+'_'+actor),db.doc('blocks/'+actor+'_'+uid));
    if (a.exists || b.exists) continue;
    const inbox = db.doc('users/'+uid+'/activity/'+key);
    const body = uid === event.replyTo ? 'replied to your comment' : event.text;
    try {
      await inbox.create({actor,name,body,path,kind,read:false,createdAt:FieldValue.serverTimestamp()});
    } catch (err) {
      if (err.code === 6) continue;
      throw err;
    }
    const devices = await db.collection('users/'+uid+'/devices').limit(25).get();
    const tokens = devices.docs.map(d=>d.get('token')).filter(t=>typeof t==='string' && t.length);
    if (!tokens.length) continue;
    const payload = {recipient:uid,activityId:key,senderName:name,body};
    if (kind === 'message') payload.chatId = path.split('/')[1];
    try {
      const result = await messaging.sendEachForMulticast({tokens,data:payload,android:{priority:'high'}});
      if (result.failureCount) console.warn('Push failures',result.failureCount,result.responses.find(r=>r.error)?.error.code);
    } catch (e) { console.error('Push failed',e.code); }
  }
}

export function listenActivity(db, messaging) {
  let work = Promise.resolve();
  return db.collection('activityQueue').orderBy('createdAt').limit(40).onSnapshot(snapshot => {
    for (const change of snapshot.docChanges()) {
      if (change.type !== 'added') continue;
      const job = change.doc;
      work = work.then(async () => {
        if (Date.now() - job.get('createdAt').toMillis() < 86400000) await deliver(db,messaging,job);
        await job.ref.delete();
      }).catch(error => {
        console.error('Activity processing failed',error.code);
        // Reconnect via Render so pending items can retry. Inbox IDs prevent duplicate alerts.
        setTimeout(() => process.exit(1),5000).unref();
      });
    }
  }, error => { console.error('Activity listener stopped',error.code); process.exit(1); });
}
