import assert from 'node:assert/strict';
import {once} from 'node:events';
import test from 'node:test';
import {credentials, wakeServer} from './render-admin.mjs';

test('missing or wrong-project identity fails closed', () => {
  assert.throws(() => credentials(null));
  assert.throws(() => credentials('{"project_id":"other","type":"service_account"}'));
});
test('wake endpoint returns no data and accepts no mutations', async t => {
  const server = wakeServer();
  server.listen(0, '127.0.0.1');
  await once(server, 'listening');
  t.after(() => server.close());
  const base = 'http://127.0.0.1:' + server.address().port;
  for (const [method,path,status] of [['GET','/wake',204],['GET','/healthz',200],
      ['POST','/wake',405],['DELETE','/wake',405],['GET','/adminJobs',404],['GET','/wake?id=x',404]]) {
    const response = await fetch(base+path,{method});
    assert.equal(response.status,status);
    assert.equal(await response.text(),path === '/healthz' ? 'ok' : '');
  }
});
