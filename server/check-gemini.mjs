import { pathToFileURL } from 'node:url';
import { defaultModel, discardBody, readProviderJson, validateProvider } from './jovi-ai.mjs';

// Offline by default. --models only asks the fixed Google API for model
// metadata. It never creates a generation, sends a prompt, or starts a server.
export async function checkGemini(env, { online = false, request = fetch } = {}) {
  const model = env.GEMINI_MODEL ?? defaultModel;
  const intentModel = env.GEMINI_INTENT_MODEL ?? model;
  const proxyToken = env.JOVI_PROXY_TOKEN;
  const apiKey = env.GEMINI_API_KEY;
  try {
    validateProvider({ model, intentModel, proxyToken, apiKey });
  } catch {
    return 'INVALID_CONFIGURATION';
  }
  if (!['127.0.0.1', '::1'].includes(env.HOST ?? '127.0.0.1') && !proxyToken) return 'MISSING_PROXY_TOKEN';
  if (!apiKey?.trim()) return 'MISSING_GEMINI_API_KEY';
  if (!online) return 'CONFIGURED_OFFLINE';
  for (const id of new Set([model, intentModel])) {
    try {
      const signal = AbortSignal.timeout(6000);
      const result = await request('https://generativelanguage.googleapis.com/v1beta/models/' + id, {
        method: 'GET', headers: { 'x-goog-api-key': apiKey.trim() },
        signal, redirect: 'error',
      });
      if (result.status !== 200) {
        discardBody(result.body);
        return 'METADATA_HTTP_' + result.status;
      }
      const body = await readProviderJson(result, signal);
      if (body?.name !== 'models/' + id || !Array.isArray(body.supportedGenerationMethods)
          || !body.supportedGenerationMethods.includes('generateContent')) return 'GENERATE_CONTENT_UNCONFIRMED';
    } catch {
      return 'METADATA_UNAVAILABLE';
    }
  }
  return 'MODELS_ADVERTISE_GENERATE_CONTENT';
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  const options = process.argv.slice(2);
  if (options.length > 1 || options.some(v => v !== '--models')) {
    console.error('Usage: node server/check-gemini.mjs [--models]');
    process.exitCode = 2;
  } else {
    const state = await checkGemini(process.env, { online: options.length === 1 });
    console.log(state);
    process.exitCode = ['CONFIGURED_OFFLINE', 'MODELS_ADVERTISE_GENERATE_CONTENT'].includes(state) ? 0 : 1;
  }
}
