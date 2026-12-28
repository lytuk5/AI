import assert from 'node:assert/strict';
import { once } from 'node:events';
import test from 'node:test';
import { checkGemini } from './check-gemini.mjs';
import { createJoviServer, defaultModel } from './jovi-ai.mjs';

const fixture = 'fictional-secret-value';
async function start(t, provider, overrides = {}) {
  const server = createJoviServer({ apiKey: fixture, fetchGemini: provider, ...overrides }).listen(0, '127.0.0.1');
  t.after(() => new Promise(resolve => { server.close(resolve); server.closeAllConnections(); }));
  await once(server, 'listening');
  const send = (route, payload) => fetch('http://127.0.0.1:' + server.address().port + '/v1/' + route, {
    method: 'POST', headers: { 'content-type': 'application/json; charset=UTF-8' }, body: JSON.stringify(payload),
  });
  return { ask: question => send('question', { question }), suggest: text => send('intent', { text }) };
}

function candidate(part = { text: '"TIME"' }) {
  return { finishReason: 'STOP', content: { role: 'model', parts: [part] } };
}

test('default Gemini REST schema gives a JSON enum, Android still gets only the known label', async t => {
  const requests = [];
  const { ask, suggest } = await start(t, async (url, options) => {
    requests.push({ url, options });
    return Response.json({ candidates: [candidate({ text: '"TIME"', thoughtSignature: 'test' })] });
  });
  assert.deepEqual(await (await suggest('Mấy giờ rồi?')).json(), { intent: 'TIME' });
  await ask('Mặt trời là gì?');
  assert.equal(requests.length, 2);
  const [intent, question] = requests.map(({ url, options }) => {
    assert.equal(url, 'https://generativelanguage.googleapis.com/v1beta/models/gemini-4-hydrogen:generateContent');
    assert.equal(options.headers['x-goog-api-key'], fixture);
    assert.equal(options.redirect, 'error');
    assert.equal(options.body.includes(fixture), false);
    const body = JSON.parse(options.body);
    assert.equal(body.generationConfig.thinkingConfig.thinkingLevel, 'LOW');
    return body;
  });
  assert.equal(intent.tools, undefined);
  assert.equal(intent.generationConfig.responseSchema, undefined);
  assert.deepEqual(intent.generationConfig.responseFormat.text, {
    mimeType: 'APPLICATION_JSON',
    schema: { type: 'string', enum: ['BATTERY','VOLUME','TIME','DATE','HELP','MUSIC_CHILL','MUSIC_FOCUS','NONE'] },
  });
  assert.deepEqual(question.tools, [{ google_search: {} }]);
  assert.equal(question.generationConfig.responseFormat, undefined);
});

test('does not suggest malformed, hidden, unsafe, multiple, or mixed-action replies', async t => {
  const outputs = [
    candidate({ text: 'TIME' }), candidate({ text: '"CALL"' }), candidate({ text: '"TIME" 0' }),
    candidate({ text: '["TIME"]' }), candidate({ text: '"TIME"', thought: true }),
    candidate({ text: '"TIME"', fileData: {} }), candidate({ text: '"TIME"', functionCall: {} }),
    { ...candidate(), safetyRatings: [{ blocked: true }] }, { ...candidate(), finishReason: 'MAX_TOKENS' },
    { ...candidate(), content: { role: 'user', parts: [{ text: '"TIME"' }] } },
    { ...candidate(), content: { parts: [{ text: '"TIME"' }, { text: '"DATE"' }] } },
  ];
  let calls = 0;
  const { suggest } = await start(t, async () => Response.json({ candidates: [outputs[calls++]] }));
  for (const _ of outputs) assert.deepEqual(await (await suggest('Time?')).json(), { intent: 'NONE' });
  assert.equal(calls, outputs.length);
});

test('server rejects additional private prompts before using quota', async t => {
  let calls = 0;
  const { ask, suggest } = await start(t, async () => { calls++; return Response.json({}); }, { requestsPerMinute: 1 });
  for (const q of ['AQ.abcdefghijklmnoqrs', '0/91/23_45', '123:456']) assert.equal((await ask(q)).status, 400);
  for (const q of ['Nhịp tim', 'Tôi tên Lan', 'Mở sổ tay', 'My appointments and notes', 'Read documents']) {
    assert.equal((await suggest(q)).status, 400);
  }
  assert.equal(calls, 0);
  assert.equal((await ask('Bầu trời màu gì?')).status, 200);
  assert.equal(calls, 1);
});

test('validates provider media type, HTTP status and bounds before showing answers', async t => {
  const replies = [
    new Response('{}', { headers: { 'content-type': 'text/html' } }),
    new Response('{}', { headers: { 'content-type': 'application/json', 'content-length': '800000' } }),
    new Response(null, { status: 204 }), new Response(fixture, { status: 503 }), new Response(fixture, { status: 504 }),
  ];
  let calls = 0;
  const { ask } = await start(t, async () => replies[calls++]);
  for (const status of [502, 502, 502, 503, 504]) {
    const res = await ask('Hi?');
    assert.equal(res.status, status);
    assert.deepEqual(await res.json(), { error: 'provider_failed' });
  }
  assert.equal(calls, replies.length);
});

test('429 Retry-After cools down only the affected model without replaying the prompt', async t => {
  let calls = 0;
  const { ask, suggest } = await start(t, async () => ++calls === 1
    ? new Response(fixture, { status: 429, headers: { 'retry-after': '120' } })
    : Response.json({ candidates: [candidate()] }), { intentModel: 'gemini-3.5-flash-lite' });
  const limited = await ask('Hi?');
  assert.equal(limited.status, 429);
  assert.equal(limited.headers.get('retry-after'), '120');
  assert.deepEqual(await limited.json(), { error: 'provider_failed' });
  const next = await ask('New prompt?');
  assert.equal(next.status, 429);
  assert.ok(Number(next.headers.get('retry-after')) > 0);
  assert.equal(calls, 1);
  assert.deepEqual(await (await suggest('Time?')).json(), { intent: 'TIME' });
  assert.equal(calls, 2);
});

test('offline checks make no requests and never print or reflect secrets', async () => {
  let calls = 0;
  const request = async () => { calls++; };
  const token = 'fixture-'.repeat(5);
  const env = { GEMINI_API_KEY: token };
  assert.equal(await checkGemini({}, { online: true, request }), 'MISSING_GEMINI_API_KEY');
  assert.equal(await checkGemini(env, { request }), 'CONFIGURED_OFFLINE');
  assert.equal(await checkGemini({ ...env, HOST: '0.0.0.0' }, { request }), 'MISSING_PROXY_TOKEN');
  assert.equal(await checkGemini({ ...env, JOVI_PROXY_TOKEN: token }, { request }), 'INVALID_CONFIGURATION');
  assert.throws(() => createJoviServer({ apiKey: token, proxyToken: token }), /GEMINI_API_KEY/);
  assert.throws(() => createJoviServer({ apiKey: 'invalid\nvalue' }), /GEMINI_API_KEY/);
  assert.equal(calls, 0);
});

test('optional metadata check deduplicates models and never requests generation', async () => {
  const env = { GEMINI_API_KEY: fixture };
  const calls = [];
  const request = async (url, opts) => {
    calls.push({ url, opts });
    return Response.json({ name: 'models/' + url.split('/').at(-1), supportedGenerationMethods: ['generateContent'] });
  };
  assert.equal(await checkGemini(env, { online: true, request }), 'MODELS_ADVERTISE_GENERATE_CONTENT');
  assert.equal(calls.length, 1);
  assert.equal(calls[0].url, 'https://generativelanguage.googleapis.com/v1beta/models/' + defaultModel);
  assert.equal(calls[0].opts.method, 'GET');
  assert.equal(calls[0].opts.body, undefined);
  assert.equal(calls[0].opts.redirect, 'error');
  assert.equal(calls[0].opts.headers['x-goog-api-key'], fixture);
  assert.equal(await checkGemini({ ...env, GEMINI_INTENT_MODEL: 'gemini-test' }, { online: true, request }), 'MODELS_ADVERTISE_GENERATE_CONTENT');
  assert.equal(calls.length, 3);
  for (const [result, status] of [[Response.json({}), 'GENERATE_CONTENT_UNCONFIRMED'],
    [new Response(fixture, { status: 403 }), 'METADATA_HTTP_403'], [new Response(fixture), 'METADATA_UNAVAILABLE']]) {
    assert.equal(await checkGemini(env, { online: true, request: async () => result }), status);
  }
});

test('only one documented JSON field is accepted before spending Gemini quota', async t => {
  let calls = 0;
  const server = createJoviServer({ apiKey: fixture, requestsPerMinute: 1, fetchGemini: async (_, opts) => {
    calls++;
    assert.equal(JSON.parse(opts.body).contents[0].parts[0].text, 'Hà Nội có "mưa" không?');
    return Response.json({});
  } });
  await new Promise(resolve => server.listen(0, '127.0.0.1', resolve));
  t.after(() => server.close());
  const send = (path, body, headers = {}) => fetch('http://127.0.0.1:' + server.address().port + '/v1/' + path,
    { method: 'POST', headers: { 'content-type': 'application/json', ...headers }, body });
  for (const [route, key] of [['question', 'question'], ['intent', 'text']]) {
    const valid = JSON.stringify({ [key]: 'Time?' });
    for (const body of [valid + valid, '{"' + key + '":"Time?","' + key + '":"Date?"}',
      JSON.stringify({ [key]: 'Date?', metadata: {} }), JSON.stringify({ [key]: 'Date?\n' }),
      JSON.stringify({ [key]: null }), JSON.stringify({ [key]: ['Time?'] })]) {
      assert.equal((await send(route, body)).status, 400);
    }
    const denied = await send(route, valid, { origin: 'https://example.com' });
    assert.equal(denied.status, 403);
    assert.equal(denied.headers.get('cache-control'), 'no-store');
  }
  assert.equal(calls, 0);
  assert.equal((await send('question', '{\n "question" : "Hà Nội có \\"mưa\\" không?"\n}')).status, 200);
  assert.equal(calls, 1);
});
