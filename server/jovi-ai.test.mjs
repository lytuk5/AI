import assert from 'node:assert/strict';
import { once } from 'node:events';
import test from 'node:test';
import { createJoviServer } from './jovi-ai.mjs';

async function start(t, configuration) {
  const server = createJoviServer(configuration).listen(0, '127.0.0.1');
  t.after(() => new Promise(resolve => server.close(resolve)));
  await once(server, 'listening');
  return question => fetch('http://127.0.0.1:' + server.address().port + '/v1/question', {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ question }),
  });
}

test('sends the key only upstream and returns answer text', async t => {
  const ask = await start(t, {
    apiKey: 'test-only',
    fetchGemini: async (url, request) => {
      assert.equal(new URL(url).hostname, 'generativelanguage.googleapis.com');
      assert.equal(request.headers['x-goog-api-key'], 'test-only');
      assert.equal(JSON.parse(request.body).contents[0].parts[0].text, 'Bầu trời màu gì?');
      return Response.json({ candidates: [{ content: { parts: [
        { thought: true, text: 'internal' },
        { text: 'Bầu trời có màu xanh.' },
      ] } }] });
    },
  });
  assert.deepEqual(await (await ask('Bầu trời màu gì?')).json(), { answer: 'Bầu trời có màu xanh.' });
});

test('rejects large questions and caps upstream requests', async t => {
  let calls = 0;
  const ask = await start(t, {
    apiKey: 'test-only',
    requestsPerMinute: 1,
    fetchGemini: async () => {
      calls++;
      return Response.json({});
    },
  });
  assert.equal((await ask('x'.repeat(9000))).status, 400);
  assert.equal((await ask('Question one?')).status, 200);
  assert.equal((await ask('Question two?')).status, 429);
  assert.equal(calls, 1);
});

test('does not request Gemini without a key', async t => {
  const ask = await start(t, {
    fetchGemini: () => assert.fail('unexpected upstream request'),
  });
  assert.equal((await ask('Hello?')).status, 503);
});
