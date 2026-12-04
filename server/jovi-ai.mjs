import { createServer } from 'node:http';
import { pathToFileURL } from 'node:url';

const geminiEndpoint = 'https://generativelanguage.googleapis.com/v1beta/models/gemini-4-hydrogen:generateContent';
const instruction = "Reply in the language of the question, in at most three short plain-text sentences. Say when unsure. You cannot operate the user's device.";

function json(response, status, payload) {
  response.writeHead(status, { 'content-type': 'application/json; charset=utf-8', 'cache-control': 'no-store' });
  response.end(JSON.stringify(payload));
}

async function readQuestion(request) {
  const chunks = [];
  let size = 0;
  for await (const chunk of request.iterator({ destroyOnReturn: false })) {
    size += chunk.length;
    if (size > 8192) return '';
    chunks.push(chunk);
  }
  try {
    const question = JSON.parse(Buffer.concat(chunks).toString('utf8'))?.question;
    return typeof question === 'string' && question.length <= 1000 ? question.trim() : '';
  } catch {
    return '';
  }
}

export function createJoviServer({ apiKey, fetchGemini = fetch, requestsPerMinute = 30 }) {
  let minute = 0;
  let used = 0;
  let active = 0;
  return createServer({ requestTimeout: 10000, headersTimeout: 5000 }, async (request, response) => {
    if (request.method !== 'POST' || request.url !== '/v1/question') {
      json(response, 404, { error: 'not_found' });
      return;
    }
    if (!apiKey) {
      json(response, 503, { error: 'unavailable' });
      return;
    }
    try {
      const question = await readQuestion(request);
      if (!question) {
        request.resume();
        json(response, 400, { error: 'invalid_question' });
        return;
      }
      const currentMinute = Math.floor(Date.now() / 60000);
      if (currentMinute !== minute) {
        minute = currentMinute;
        used = 0;
      }
      if (used >= requestsPerMinute || active >= 4) {
        json(response, 429, { error: 'rate_limit' });
        return;
      }
      used++;
      active++;
      try {
        const upstream = await fetchGemini(geminiEndpoint, {
          method: 'POST',
          headers: { 'content-type': 'application/json', 'x-goog-api-key': apiKey },
          body: JSON.stringify({
            contents: [{ parts: [{ text: question }] }],
            systemInstruction: { parts: [{ text: instruction }] },
            generationConfig: { maxOutputTokens: 768 },
          }),
          redirect: 'error',
          signal: AbortSignal.timeout(20000),
        });
        if (!upstream.ok) {
          await upstream.body?.cancel();
          json(response, upstream.status === 429 ? 429 : 502, { error: 'provider_failed' });
          return;
        }
        const result = await upstream.json();
        const parts = result.candidates?.[0]?.content?.parts ?? [];
        const answer = parts.filter(part => !part.thought && typeof part.text === 'string')
          .map(part => part.text).join('').trim();
        json(response, 200, { answer: Array.from(answer).slice(0, 1800).join('') });
      } finally {
        active--;
      }
    } catch {
      if (!response.destroyed && !response.headersSent) {
        json(response, 502, { error: 'provider_failed' });
      }
    }
  });
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  createJoviServer({ apiKey: process.env.GEMINI_API_KEY })
    .listen(Number(process.env.PORT ?? 8080), process.env.HOST ?? '127.0.0.1');
}
