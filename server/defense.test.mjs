import assert from 'node:assert/strict';
import { once } from 'node:events';
import test from 'node:test';
import { createJoviServer } from './jovi-ai.mjs';

async function local(t, options) {
  const server = createJoviServer({ apiKey: 'fake', ...options }).listen(0, '127.0.0.1');
  t.after(() => new Promise(resolve => { server.close(resolve); server.closeAllConnections(); }));
  await once(server, 'listening');
  return (question, headers = {}, route = 'question') => fetch('http://127.0.0.1:' + server.address().port + '/v1/' + route, {
    method: 'POST', headers: { 'content-type': 'application/json', ...headers },
    body: JSON.stringify(route === 'intent' ? { text: question } : { question }),
  });
}

test('proxy credential applies to both routes before quota and stays local', async t => {
  const proxyToken = 'local-fixture-'.repeat(3);
  let calls = 0;
  const ask = await local(t, { proxyToken, requestsPerMinute: 1, fetchGemini: async (_, init) => {
    calls++;
    assert.equal(JSON.stringify(init).includes(proxyToken), false);
    return Response.json({});
  } });
  for (const route of ['question', 'intent']) {
    for (const authorization of ['', 'Bearer ' + 'a'.repeat(proxyToken.length)]) {
      const response = await ask('Help?', { authorization }, route);
      assert.equal(response.status, 401);
      assert.deepEqual(await response.json(), { error: 'unauthorized' });
    }
  }
  assert.equal(calls, 0);
  assert.equal((await ask('Help?', { authorization: 'Bearer ' + proxyToken })).status, 200);
  assert.equal(calls, 1);
});

test('invalid limits, token, private data and malformed input never reach provider', async t => {
  for (const option of [{ proxyToken: '' }, { proxyToken: 'short' }, { timeoutMs: -1 }, { requestsPerMinute: NaN }]) {
    assert.throws(() => createJoviServer(option));
  }
  let calls = 0;
  const ask = await local(t, { fetchGemini: async () => { calls++; return Response.json({}); } });
  for (const question of ['Tên của tôi?', 'Ngày sinh của mình?', 'My diagnosis?', 'My medications?', 'so ho chieu', 'my passport', 'refresh token', 'token=abc', 'Bearer abcdefghi', 'test\u0000', 'abc\ud800', 'github_pat_abcdefghijkl']) {
    assert.equal((await ask(question)).status, 400);
  }
  assert.equal((await ask('Hello', { 'content-encoding': 'br' })).status, 415);
  assert.equal((await ask('Hello', { 'content-type': 'application/json;charset=utf-16' })).status, 415);
  assert.equal(calls, 0);
});

test('refuses ambiguous, spoofed or unrenderable citations', async t => {
  const meta = { groundingSupports: [{ segment: { endIndex: 2 }, groundingChunkIndices: [0] }] };
  const item = { finishReason: 'STOP', content: { parts: [{ text: 'OK' }] }, groundingMetadata: meta };
  const result = { candidates: [item] };
  const ask = await local(t, { fetchGemini: async () => Response.json(result) });
  for (const uri of ['https://bad..example/', 'https://bad.example/%0a', 'https://bad.example/\u202e']) {
    meta.groundingChunks = [{ web: { uri } }];
    assert.equal((await (await ask('Hello')).json()).answer, '');
  }
  meta.groundingChunks = Array.from({ length: 6 }, (_, i) => ({ web: { uri: 'https://source.example/' + i } }));
  meta.groundingSupports[0].groundingChunkIndices = [0, 1, 2, 3, 4, 5];
  assert.equal((await (await ask('Hello')).json()).answer, '');
  meta.groundingSupports[0].groundingChunkIndices.pop();
  assert.equal((await (await ask('Hello')).json()).sources.length, 5);
  result.candidates.push(item);
  assert.equal((await (await ask('Hello')).json()).answer, '');
});
