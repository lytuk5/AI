import assert from 'node:assert/strict';
import { once } from 'node:events';
import test from 'node:test';
import { createJoviServer } from './jovi-ai.mjs';

const source = { title: 'News', url: 'https://news.example/story' };
const empty = { answer: '', sources: [], searchSuggestions: '' };
const expected = answer => ({ answer, sources: [source], searchSuggestions: '' });
function grounded(text) {
  return { candidates: [{
    finishReason: 'STOP', content: { parts: [{ text }] },
    groundingMetadata: {
      groundingChunks: [{ web: { title: source.title, uri: source.url } }],
      groundingSupports: [{ segment: { text, endIndex: Buffer.byteLength(text) }, groundingChunkIndices: [0] }],
    },
  }] };
}
const answer = text => Response.json(grounded(text));

async function start(t, configuration) {
  const server = createJoviServer({ fetchGemini: () => assert.fail('unexpected request'), ...configuration }).listen(0, '127.0.0.1');
  t.after(() => new Promise(resolve => { server.close(resolve); server.closeAllConnections(); }));
  await once(server, 'listening');
  return (question, options = {}, path = '/v1/question') => fetch('http://127.0.0.1:' + server.address().port + path, {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ question }), ...options,
  });
}

function intent(ask, text, extra = {}) {
  return ask('', { body: JSON.stringify({ text, ...extra }) }, '/v1/intent');
}

function enumResult(text) {
  return { candidates: [{ finishReason: 'STOP', content: { parts: [{ text }] } }] };
}

test('intent allows only a single enum, without search, tools or session data', async t => {
  const labels = ['BATTERY', 'VOLUME', 'TIME', 'DATE', 'HELP', 'MUSIC_CHILL', 'MUSIC_FOCUS', 'NONE'];
  const samples = ['Máy còn mấy phần trăm pin?', 'Volume level?', 'Mấy giờ rồi?', 'Ngày mấy rồi?',
    'What can you do?', 'Tao muốn nghe nhạc chill.', 'Nhạc để học bài', 'Hello'];
  let index = 0;
  const ask = await start(t, {
    apiKey: 'test-only', intentModel: 'gemini-test',
    fetchGemini: async (url, options) => {
      assert.equal(url, 'https://generativelanguage.googleapis.com/v1beta/models/gemini-test:generateContent');
      const body = JSON.parse(options.body);
      assert.equal(body.tools, undefined);
      assert.deepEqual(body.contents, [{ role: 'user', parts: [{ text: samples[index] }] }]);
      assert.equal(body.generationConfig.responseMimeType, 'text/x.enum');
      assert.deepEqual(body.generationConfig.responseSchema.enum, labels);
      assert.ok(body.generationConfig.maxOutputTokens <= 128);
      return Response.json(enumResult(labels[index++]));
    },
  });
  for (const [i, sample] of samples.entries()) {
    const response = await intent(ask, sample);
    assert.equal(response.headers.get('cache-control'), 'no-store');
    assert.deepEqual(await response.json(), { intent: labels[i] });
  }
});

test('intent fails closed on arbitrary actions, partial and ambiguous output', async t => {
  const good = enumResult('TIME').candidates[0];
  const results = [
    enumResult('CALL'), enumResult('TIME\nopen app'), enumResult('{"intent":"TIME"}'), {},
    { candidates: [good, good] }, { candidates: [{ ...good, finishReason: 'MAX_TOKENS' }] },
    { candidates: [good], promptFeedback: { blockReason: 'SAFETY' } },
    { candidates: [{ ...good, content: { parts: [{ text: 'TIME' }, { text: 'DATE' }] } }] },
    { candidates: [{ ...good, content: { parts: [{ thought: true, text: 'TIME' }] } }] },
  ];
  const ask = await start(t, { apiKey: 'test-only', fetchGemini: async () => Response.json(results.shift()) });
  for (const _ of [...results]) assert.deepEqual(await (await intent(ask, 'Time?')).json(), { intent: 'NONE' });
});

test('intent privacy and format checks run before the quota shared with search', async t => {
  let calls = 0;
  const ask = await start(t, { apiKey: 'test-only', requestsPerMinute: 1,
    fetchGemini: async () => { calls++; return answer('ok'); } });
  for (const sample of ['Gọi cho Hoa', 'Nhắn tin cho An', 'Tin nhắn mới', 'Mật khẩu', 'o.t.p',
    'Mã PIN', 'x@y.example', 'My phone number', 'Số tài khoản', '1234', 'x'.repeat(241), {}, false, null]) {
    assert.equal((await intent(ask, sample)).status, 400, String(sample));
  }
  assert.equal((await intent(ask, 'Time?', { contacts: 'private' })).status, 400);
  assert.equal(calls, 0);
  assert.equal((await ask('Hello')).status, 200);
  assert.equal((await intent(ask, 'Time?')).status, 429);
  assert.equal(calls, 1);
});

test('intent timeout, missing credentials and provider failure never return a command', { timeout: 3000 }, async t => {
  const disabled = await start(t, {});
  assert.equal((await intent(disabled, 'Time?')).status, 503);
  const ask = await start(t, { apiKey: 'test-only', timeoutMs: 30,
    fetchGemini: async (_, { signal }) => { await once(signal, 'abort'); throw signal.reason; } });
  const response = await intent(ask, 'Time?');
  assert.equal(response.status, 504);
  assert.deepEqual(await response.json(), { error: 'provider_failed' });
});

test('enables Search, sends only the question upstream, and returns supported text with citations', async t => {
  const text = 'Bầu trời có màu xanh.';
  const searchSuggestions = '<div><a href="https://www.google.com/search?q=sky">Sky</a></div>';
  const ask = await start(t, {
    apiKey: 'test-only',
    fetchGemini: async (url, request) => {
      assert.equal(url, 'https://generativelanguage.googleapis.com/v1beta/models/gemini-4-hydrogen:generateContent');
      assert.equal(request.headers['x-goog-api-key'], 'test-only');
      assert.deepEqual(JSON.parse(request.body).tools, [{ google_search: {} }]);
      assert.deepEqual(JSON.parse(request.body).contents, [{ role: 'user', parts: [{ text: 'Bầu trời màu gì?' }] }]);
      assert.ok(!request.body.includes('private'));
      const result = grounded(text);
      const candidate = result.candidates[0];
      candidate.content.parts.unshift({ thought: true, text: 'internal' });
      candidate.groundingMetadata.groundingSupports[0].segment.partIndex = 1;
      candidate.groundingMetadata.searchEntryPoint = { renderedContent: searchSuggestions };
      return Response.json(result);
    },
  });
  assert.equal((await ask('', { body: JSON.stringify({ question: 'Bầu trời màu gì?', contacts: 'private' }) })).status, 400);
  const response = await ask('Bầu trời màu gì?');
  assert.deepEqual(await response.json(), { ...expected(text), searchSuggestions });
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
  const limited = await ask('Question two?');
  assert.equal(limited.status, 429);
  assert.ok(Number(limited.headers.get('retry-after')) > 0);
  assert.equal(calls, 1);
});

test('does not request Gemini without a key', async t => {
  const ask = await start(t, {
    fetchGemini: () => assert.fail('unexpected upstream request'),
  });
  assert.equal((await ask('Hello?')).status, 503);
});

test('accepts Android content type and allows model selection on a fixed host', async t => {
  assert.throws(() => createJoviServer({ model: 'gemini-abc?extra=1' }), /GEMINI_MODEL/);
  const ask = await start(t, {
    apiKey: 'test-only', model: 'gemini-test',
    fetchGemini: async (url, request) => {
      assert.equal(url, 'https://generativelanguage.googleapis.com/v1beta/models/gemini-test:generateContent');
      assert.equal(request.redirect, 'error');
      assert.equal(JSON.parse(request.body).contents[0].parts[0].text, 'Xin chào');
      return answer('Chào bạn.');
    },
  });
  const response = await ask('  Xin chào  ', { headers: { 'Content-Type': 'application/json; charset=UTF-8' } });
  assert.equal(response.headers.get('cache-control'), 'no-store');
  assert.deepEqual(await response.json(), expected('Chào bạn.'));
});

test('rejects malformed JSON, invalid UTF-8 and invalid questions before using quota', async t => {
  let calls = 0;
  const ask = await start(t, {
    apiKey: 'test-only', requestsPerMinute: 1, fetchGemini: async () => { calls++; return answer('ok'); },
  });
  for (const bad of [null, {}, 2, false, '\n  ', 'a'.repeat(1001)]) {
    assert.equal((await ask(bad)).status, 400);
  }
  const invalid = Buffer.concat([Buffer.from('{"question":"'), Buffer.of(255), Buffer.from('"}')]);
  assert.equal((await ask('', { body: invalid })).status, 400);
  assert.equal((await ask('', { body: 'broken' })).status, 400);
  assert.equal((await ask('hello', { headers: { 'Content-Type': 'text/plain' } })).status, 415);
  assert.equal((await ask('hello', { method: 'PUT' })).status, 404);
  assert.equal((await ask('a'.repeat(1000))).status, 200);
  assert.equal(calls, 1);
});

test('enforces upload size for chunked requests with no declared length', async t => {
  const ask = await start(t, { apiKey: 'test-only' });
  async function* stream() {
    yield Buffer.from('{"question":"A"}');
    yield Buffer.alloc(8192, 32);
  }
  assert.equal((await ask('', { body: stream(), duplex: 'half' })).status, 400);
});

test('does not expose provider errors and releases capacity after failures', async t => {
  const providers = [
    () => new Response('private', { status: 429 }),
    () => new Response('private', { status: 403 }),
    () => new Response('not-json'),
    () => answer('a'.repeat(131072)),
    () => { throw new Error('private'); },
    () => answer('ok'),
  ];
  const ask = await start(t, { apiKey: 'test-only', fetchGemini: async () => providers.shift()() });
  for (const status of [429, 502, 502, 502, 502]) {
    const response = await ask('test');
    assert.equal(response.status, status);
    assert.deepEqual(await response.json(), { error: 'provider_failed' });
  }
  assert.deepEqual(await (await ask('test')).json(), expected('ok'));
});

test('suppresses blocked, partial, internal, oversized and ungrounded responses', async t => {
  const data = [
    { candidates: [{ ...grounded('blocked').candidates[0], finishReason: 'SAFETY' }] },
    { ...grounded('blocked'), promptFeedback: { blockReason: 'SAFETY' } },
    { candidates: [{ ...grounded('partial').candidates[0], finishReason: 'MAX_TOKENS' }] },
    { candidates: [{ ...grounded('hidden').candidates[0], content: { parts: [{ thought: true, text: 'hidden' }] } }] },
    { candidates: [{ finishReason: 'STOP', content: { parts: [{ text: 'no evidence' }] } }] },
    grounded('🌞'.repeat(1800) + 'a'),
  ];
  const ask = await start(t, { apiKey: 'test-only', fetchGemini: async () => Response.json(data.shift()) });
  for (const _ of [...data]) {
    assert.deepEqual(await (await ask('test')).json(), empty);
  }
});

test('requires valid UTF-8 offsets and coverage for all claims and numbers', async t => {
  const first = 'Nhiệt độ ở đây là 30 °C.';
  const second = 'Nắng nhẹ ☀️.';
  const text = first + ' ' + second;
  const result = grounded(text);
  const meta = result.candidates[0].groundingMetadata;
  const more = { title: 'Weather', url: 'https://weather.example/forecast' };
  meta.groundingChunks.push({ web: { title: more.title, uri: more.url } }, { web: { uri: 'https://unused.example/' } });
  meta.groundingSupports = [
    { segment: { text: first, endIndex: Buffer.byteLength(first) }, groundingChunkIndices: [0] },
    { segment: { text: second, startIndex: Buffer.byteLength(first) + 1, endIndex: Buffer.byteLength(text) },
      groundingChunkIndices: [1, 0, 0] },
  ];
  const ask = await start(t, { apiKey: 'test-only', fetchGemini: async () => Response.json(result) });
  assert.deepEqual(await (await ask('test')).json(), { ...expected(text), sources: [source, more] });
  meta.groundingSupports[1].segment.startIndex = first.length + 1;
  assert.deepEqual(await (await ask('test')).json(), empty);
  meta.groundingSupports.pop();
  assert.deepEqual(await (await ask('test')).json(), empty);
  result.candidates[0].content.parts[0].text = first + ' 900';
  assert.deepEqual(await (await ask('test')).json(), empty);
});

test('rejects invalid source links and bogus source indices', async t => {
  const result = grounded('A claim');
  const meta = result.candidates[0].groundingMetadata;
  const ask = await start(t, { apiKey: 'test-only', fetchGemini: async () => Response.json(result) });
  for (const uri of ['javascript:alert(1)', 'https://127.0.0.1/', 'https://localhost/', 'http://a.example/',
    'https://a.example@b.example/', 'https://[::1]/', 'https://bad%host.example/', 'https://x.example/\nhttps://bad.example/']) {
    meta.groundingChunks[0].web.uri = uri;
    assert.deepEqual(await (await ask('test')).json(), empty);
  }
  meta.groundingChunks[0].web.uri = source.url;
  meta.groundingSupports[0].groundingChunkIndices = [-1, 4, '0'];
  assert.deepEqual(await (await ask('test')).json(), empty);
});

test('keeps Unicode intact and never truncates the associated search widget', async t => {
  const text = '☀'.repeat(1799) + 'a';
  const result = grounded(text);
  const ask = await start(t, { apiKey: 'test-only', fetchGemini: async () => Response.json(result) });
  assert.deepEqual(await (await ask('test')).json(), expected(text));
  result.candidates[0].groundingMetadata.searchEntryPoint = { renderedContent: 'ẫ'.repeat(21000) };
  assert.deepEqual(await (await ask('test')).json(), empty);
});

test('does not forward obvious secrets or personal details to the search service', async t => {
  let calls = 0;
  const ask = await start(t, {
    apiKey: 'test-only', fetchGemini: async () => { calls++; return answer('test'); },
  });
  for (const question of ['Mã OTP của tôi?', 'pass\u200bword 0000', 'Tìm số ０９１２ ３４５ ６７８', 'x@y.example',
    'đọc tin nhắn mới', 'Mật khẩu của tôi là gì?', 'What is my bank account?', 'Số căn cước']) {
    assert.equal((await ask(question)).status, 400);
  }
  assert.equal(calls, 0);
});

test('limits in-flight calls and cancels provider work when mobile disconnects', { timeout: 5000 }, async t => {
  let calls = 0;
  let ready, cancelled, finish;
  const pending = new Promise(resolve => { ready = resolve; });
  const aborted = new Promise(resolve => { cancelled = resolve; });
  const release = new Promise(resolve => { finish = resolve; });
  const ask = await start(t, {
    apiKey: 'test-only',
    fetchGemini: async (url, { signal }) => {
      if (++calls === 4) ready();
      if (calls === 5) return answer('replacement');
      await Promise.race([release, once(signal, 'abort').then(() => {
        cancelled();
        throw signal.reason;
      })]);
      return answer('ok');
    },
  });
  const controller = new AbortController();
  const first = ask('one', { signal: controller.signal }).catch(error => error.name);
  const others = [ask('two'), ask('three'), ask('four')];
  await pending;
  const blocked = await ask('five');
  assert.equal(blocked.status, 429);
  assert.equal(blocked.headers.get('retry-after'), '1');
  assert.equal(calls, 4);
  controller.abort();
  assert.equal(await first, 'AbortError');
  await aborted;
  assert.deepEqual(await (await ask('six')).json(), expected('replacement'));
  assert.equal(calls, 5);
  finish();
  for (const result of await Promise.all(others)) assert.equal(result.status, 200);
});

test('provider timeout is bounded and returned as a generic gateway timeout', { timeout: 3000 }, async t => {
  const ask = await start(t, {
    apiKey: 'test-only', timeoutMs: 25,
    fetchGemini: async (url, { signal }) => {
      await once(signal, 'abort');
      throw signal.reason;
    },
  });
  const response = await ask('test');
  assert.equal(response.status, 504);
  assert.deepEqual(await response.json(), { error: 'provider_failed' });
});

test('provider deadline covers stalled JSON streams and releases all four slots', { timeout: 3000 }, async t => {
  let cancelled = 0;
  const ask = await start(t, {
    apiKey: 'test-only', timeoutMs: 75,
    fetchGemini: async () => cancelled === 4 ? answer('ok') : new Response(new ReadableStream({
      start(controller) { controller.enqueue(Buffer.from('{')); },
      cancel() { cancelled++; return new Promise(() => {}); },
    }), { headers: { 'content-type': 'application/json' } }),
  });
  const replies = await Promise.all([ask('Test?'), intent(ask, 'Time?'), ask('Test?'), intent(ask, 'Date?')]);
  assert.deepEqual(replies.map(r => r.status), [504, 504, 504, 504]);
  assert.equal(cancelled, 4);
  assert.deepEqual(await (await ask('Test?')).json(), expected('ok'));
});

test('failed body cleanup does not hide an upstream quota limit or trigger a replay', async t => {
  let calls = 0;
  const ask = await start(t, { apiKey: 'test-only', fetchGemini: async () => {
    calls++;
    return new Response(new ReadableStream({ cancel() { throw new Error('unavailable'); } }),
      { status: 429, headers: { 'retry-after': '60' } });
  } });
  assert.equal((await ask('One?')).status, 429);
  assert.equal((await ask('Two?')).status, 429);
  assert.equal(calls, 1);
});

test('mobile disconnect cancels a stalled provider body after headers', { timeout: 3000 }, async t => {
  const ready = Promise.withResolvers();
  const cancelled = Promise.withResolvers();
  const ask = await start(t, { apiKey: 'test-only', fetchGemini: async () => new Response(new ReadableStream({
    pull() { ready.resolve(); },
    cancel() { cancelled.resolve(); },
  }), { headers: { 'content-type': 'application/json' } }) });
  const controller = new AbortController();
  const request = ask('Test?', { signal: controller.signal });
  await ready.promise;
  controller.abort();
  await assert.rejects(request, { name: 'AbortError' });
  await cancelled.promise;
});

test('suppresses answer characters Android cannot render and falls back to safe source labels', async t => {
  let result;
  const ask = await start(t, { apiKey: 'test-only', fetchGemini: async () => Response.json(result) });
  for (const text of ['Thời\u200b tiết', 'Tin\u0085 mới', 'Ẩn\u2060 chữ']) {
    result = grounded(text);
    assert.deepEqual(await (await ask('Test?')).json(), empty);
  }
  result = grounded('Mưa.\nTrời lạnh.');
  for (const title of ['Source: News', 'https://other.example/', 'News\ud800']) {
    result.candidates[0].groundingMetadata.groundingChunks[0].web.title = title;
    const reply = await (await ask('Test?')).json();
    assert.equal(reply.answer, 'Mưa.\nTrời lạnh.');
    assert.deepEqual(reply.sources, [{ ...source, title: 'news.example' }]);
  }
});

test('keeps codes and private queries off the network before counting quota', async t => {
  const forwarded = [];
  const ask = await start(t, {
    apiKey: 'test-only', requestsPerMinute: 5,
    fetchGemini: async (_, options) => {
      forwarded.push(JSON.parse(options.body).contents[0].parts[0].text);
      return answer('ok');
    },
  });
  for (const q of [
    'Mã kích hoạt 123456', 'Mã 123456 là gì?', 'Mã 12 34', 'ma xac\u200bthuc', 'Số dư: 100.000 VND',
    'Số tài khoản 123456789', 'Tại sao số dư giảm?', 'Địa chỉ nhà tôi ở đâu?', 'Tôi đang ở đâu?',
    'Activation code', 'Your balance is $50', 'What is my home address?', 'Where am I?', 'What is my current location?', 'Mình bây giờ đang ở đâu?',
    '１２３ ４５６', 'một hai ba bốn năm sáu', 'Tìm mã O.T.P', 'Số-tài-khoản', 'O\u200bTP',
    'Tiền điện tháng này của tôi là bao nhiêu?', 'Mã đăng nhập', 'Mã thanh toán 3720',
    'Where do I live?', 'Account number', 'Tìm 123 456', 'Balance: 100 VND', 'Code: 12-34',
    'My heart rate', 'Số bước của mình', 'Bảo mật mã xác nhận', 'https://example.org/private',
  ]) {
    const response = await ask(q);
    assert.equal(response.status, 400, q);
    assert.deepEqual(await response.json(), { error: 'invalid_question' });
  }
  assert.deepEqual(forwarded, []);
  const examples = ['Nhịp tim là gì?', 'What is sleep?', 'Thời tiết Hà Nội ngày mai',
    'Pin điện thoại hoạt động thế nào?', 'Địa chỉ Đại học Nguyễn Tất Thành ở đâu?'];
  for (const q of examples) assert.equal((await ask(q)).status, 200, q);
  assert.deepEqual(forwarded, examples);
});
