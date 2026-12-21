import test from 'node:test';
import assert from 'node:assert/strict';
import {authorize} from './admin.mjs';
import {deliver,resolveActivity} from './activity.mjs';

const fixtures = {
  'posts/p':{authorId:'bob',likedBy:['alice']},
  'posts/p/comments/one':{authorId:'carol'},
  'posts/p/comments/two':{authorId:'alice',parentId:'one'},
  'chats/chat/messages/m':{senderId:'alice',text:'private'},
  'chats/chat':{members:['alice','bob','carol'],mutedBy:['carol']},
  'boards/b':{collegeId:'college'},
  'boards/b/threads/t':{authorId:'bob',upvotedBy:['alice']},
  'boards/b/threads/anon':{isAnonymous:true,upvotedBy:['alice']},
  'follows/alice_bob':{followerId:'alice',followeeId:'bob'},
  'resources/r':{authorId:'bob',upvotedBy:['alice']},
  'doubts/q':{authorId:'bob'},
  'doubts/q/answers/a':{authorId:'alice'},
  'users/alice':{name:'Alice'}
};
const resolve = (kind,path,actor='alice') => resolveActivity({actor,kind,path}, p=>fixtures[p]);
test('recipients come from the source interaction',async()=>{
  for(const [kind,path] of [['like','posts/p'],['vote','resources/r'],['vote','boards/b/threads/t'],
    ['answer','doubts/q/answers/a'],['follow','follows/alice_bob']]) {
    assert.deepEqual((await resolve(kind,path)).recipients,['bob']);
  }
  assert.deepEqual((await resolve('comment','posts/p/comments/two')).recipients,['bob','carol']);
});
test('rejects fake activity and never identifies anonymous authors',async()=>{
  assert.equal(await resolve('vote','boards/b/threads/anon'),undefined);
  assert.equal(await resolve('like','posts/p','eve'),undefined);
  assert.equal(await resolve('message','chats/chat/messages/m','eve'),undefined);
  assert.equal(await resolve('message','users/bob/devices/private'),undefined);
});
test('muted recipients, self, blocks and replays do not generate pushes',async()=>{
  const inbox = new Map();
  const sent = [];
  let blocked = true;
  const db = {
    doc:key=>({get:async()=>({data:()=>fixtures[key]}),create:async value=>{
      if(inbox.has(key)) throw {code:6};
      inbox.set(key,value);
    }}),
    getAll:async()=>[{exists:blocked},{exists:false}],
    collection:()=>({limit:()=>({get:async()=>({docs:[{get:()=>'test-token'}]})})})
  };
  const messaging={sendEachForMulticast:async msg=>{sent.push(msg);return {failureCount:0}}};
  const job={data:()=>({actor:'alice',path:'chats/chat/messages/m',kind:'message'})};
  await deliver(db,messaging,job);
  assert.equal(inbox.size,0);
  blocked=false;
  await deliver(db,messaging,job);
  await deliver(db,messaging,job);
  assert.equal(inbox.size,1);
  assert.equal(sent.length,1);
  assert.equal(sent[0].data.recipient,'bob');
  assert.equal(sent[0].data.chatId,'chat');
  assert.equal(sent[0].data.body,'sent a message');
});
test('admin editing covers local alumni without allowing privilege changes',()=>{
  const actor={role:'admin',collegeId:'a'};
  const job={action:'edit',actor:'staff',target:'user',collegeId:'a'};
  authorize(actor,job,{role:'alumni',collegeId:'a'});
  assert.throws(()=>authorize(actor,job,{role:'admin',collegeId:'a'}));
  assert.throws(()=>authorize(actor,job,{role:'alumni',collegeId:'b'}));
  assert.throws(()=>authorize(actor,{...job,action:'alumni'},{role:'alumni',collegeId:'a'}));
});

test('story likes require a matching live story, viewer and like', async () => {
  const job = {actor:'alice',kind:'storyLike',path:'stories/s/likes/alice'};
  const docs = {'stories/s':{authorId:'bob',seenBy:['alice'],expiresAt:{toMillis:()=> Date.now()+10000}},[job.path]:{}};
  const read = async path => docs[path];
  assert.deepEqual((await resolveActivity(job,read)).recipients,['bob']);
  assert.equal(await resolveActivity({...job,actor:'someone'},read),undefined);
  docs['stories/s'].expiresAt.toMillis=()=>0;
  assert.equal(await resolveActivity(job,read),undefined);
  delete docs[job.path];
  assert.equal(await resolveActivity(job,read),undefined);
});
