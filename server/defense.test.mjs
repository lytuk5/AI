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
  for (const uri of ['https://bad..example/', 'https://bad.example/%0a', 'https://bad.example/\u202e',
    'https://bad.example-/', 'https://news.example/' + 'ộ'.repeat(300), 'HTTPS://news.example/',
    'https://' + 'a'.repeat(60) + '.' + 'b'.repeat(60) + '.example/']) {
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

test('grouped numbers and invisible input never reach either provider route', async t => {
  let calls = 0;
  const ask = await local(t, { requestsPerMinute: 1, fetchGemini: async () => {
    calls++;
    return Response.json({});
  } });
  for (const route of ['question', 'intent']) {
    for (const input of ['090/123/4567', '090_123_4567', '090:123:4567', '０９０／１２３／４５６７',
      '09\u200b0/123/4567', '090‑123‑4567', '٠٩٠•١٢٣•٤٥٦٧', '+84 (90) 123·4567',
      '090−123−4567', '\u200b\ufeff', '\u2060', '\u0301']) {
      assert.equal((await ask(input, {}, route)).status, 400);
    }
  }
  assert.equal(calls, 0);
  assert.equal((await ask('What year is it?')).status, 200);
  assert.equal(calls, 1);
});

test('the Vietnamese city qualifier is distinct from OTP on both routes', async t => {
  const sent = [];
  const ask = await local(t, { fetchGemini: async (_, options) => {
    sent.push(JSON.parse(options.body).contents[0].parts[0].text);
    return Response.json({});
  } });
  const publicQueries = ['Trời có mưa ở TP.HCM không?', 'thoi tiet o tp hcm', 'Ở TP. Hồ Chí Minh',
    'Mưa ở TP. Hà Nội?', 'Sáng nay ở TP Đà Nẵng', 'ở TP.Huế và ở TP.HCM'];
  for (const route of ['question', 'intent']) {
    for (const text of ['OTP', 'O T P', 'O.T.P HCM', 'O.TP HCM', 'O TP', 'OT P', 'Mã O TP HCM',
      'O TP 1234', 'Ở TP.HCM có O.T.P', 'OTP ở TP.HCM', 'ở TP.HCM mật khẩu', 'ở TP.HCM 090/123/4567',
      'οτρ', 'ОТР', '0TP', 'OTPA123', 'O TP HCM ٤٥٦٧', 'O TP HCM123', 'ở TP.HCM mã xác minh',
      'O\u200bTP HCM', 'OTPAB12CD', 'о\u200bтp ١٢٣٤', 'ＯＴＰ１２３４', 'O TP HCM là 12-34']) {
      assert.equal((await ask(text, {}, route)).status, 400, text);
    }
    for (const text of publicQueries) assert.equal((await ask(text, {}, route)).status, 200, text);
  }
  assert.deepEqual(sent, [...publicQueries, ...publicQueries]);
  const decomposed = 'Thời tiết ở TP.\u00a0HCM?';
  assert.equal((await ask(decomposed)).status, 200);
  assert.equal(sent.at(-1), decomposed);
});
