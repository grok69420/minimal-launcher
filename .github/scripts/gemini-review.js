#!/usr/bin/env node
// Independent code review by Gemini 4 Hydrogen at the "medium" thinking level.
//
// Usage (CI):  GEMINI_API_KEY=... node .github/scripts/gemini-review.js [diff-file]
// With a diff file it reviews that change; without one it audits the whole app.
// The review is printed as Markdown on stdout.
const fs = require('fs');
const path = require('path');

const MODEL = process.env.GEMINI_MODEL || 'gemini-4-hydrogen';
const THINKING_LEVEL = process.env.GEMINI_THINKING_LEVEL || 'medium';
const API = 'https://generativelanguage.googleapis.com/v1beta/models';
const MAX_CHARS = 400000; // keeps the request well inside the context window

// Files that make up the app. Lock files, binaries and keystores are skipped.
const INCLUDE = [/^App\.js$/, /^index\.js$/, /^src\/.*\.js$/, /^__tests__\/.*\.js$/,
  /^android\/app\/src\/main\/.*\.(kt|xml)$/, /^android\/app\/build\.gradle$/,
  /^\.github\/workflows\/.*\.yml$/, /^package\.json$/];

function listFiles(root, dir = '') {
  const out = [];
  for (const entry of fs.readdirSync(path.join(root, dir), {withFileTypes: true})) {
    if (['node_modules', '.git', 'build', '.gradle'].includes(entry.name)) continue;
    const rel = dir ? `${dir}/${entry.name}` : entry.name;
    if (entry.isDirectory()) out.push(...listFiles(root, rel));
    else if (INCLUDE.some(re => re.test(rel))) out.push(rel);
  }
  return out.sort();
}

const BRIEF = `You are a senior Android and React Native reviewer doing an independent
audit of "Minimal Launcher": an Android home-screen launcher (React Native 0.73,
Kotlin native modules) that blocks distracting apps with a foreground service and a
full-screen overlay, protected by a 4-digit PIN. It is sideloaded as an APK, uses
Sentry for crash reports, and must never send app names or package names off the device.

Review against current best practice for: correctness and crash risk; security and
privacy (PIN storage, exported components, intents, permissions, telemetry);
accessibility (TalkBack labels and roles, touch targets of at least 48dp, contrast);
UI/UX; performance and battery; testing; CI/CD and release.

Rules: only report problems you can point to in the code below, with file and line.
Do not invent files or APIs. Rank findings most severe first. For each give: severity
(high/medium/low), file:line, the problem, and a concrete fix. End with a short list of
anything you checked and found sound. Reply in Markdown.`;

function buildPrompt({files, diff}) {
  let body = '';
  if (diff) {
    const cut = diff.length > MAX_CHARS / 2;
    const shown = cut ? `${diff.slice(0, MAX_CHARS / 2)}\n(Diff truncated.)` : diff;
    body += `\n\n## Change under review (unified diff)\n\n\`\`\`diff\n${shown}\n\`\`\``;
  }
  for (const f of files) {
    const chunk = `\n\n## File: ${f.path}\n\n\`\`\`\n${f.content}\n\`\`\``;
    if (body.length + chunk.length > MAX_CHARS) {
      body += `\n\n(Further files omitted to fit the request.)`;
      break;
    }
    body += chunk;
  }
  const task = diff
    ? 'Review the change above. Use the full files only for context.'
    : 'Audit the whole app below.';
  return `${BRIEF}\n\n${task}${body}`;
}

function buildRequest(prompt) {
  return {
    contents: [{role: 'user', parts: [{text: prompt}]}],
    generationConfig: {thinkingConfig: {thinkingLevel: THINKING_LEVEL}},
  };
}

function extractText(response) {
  const parts = response?.candidates?.[0]?.content?.parts || [];
  const text = parts.filter(p => !p.thought && p.text).map(p => p.text).join('');
  if (!text) throw new Error(`Gemini returned no text: ${JSON.stringify(response).slice(0, 500)}`);
  return text;
}

// Gemini answers 500 or 503 when busy; retry those with growing waits.
// 429 means the key's quota is used up: retrying only burns more of it.
const RETRYABLE = new Set([500, 503]);
async function postWithRetry(url, options, {fetchFn = fetch, retries = 4, baseDelayMs = 15000} = {}) {
  for (let attempt = 0; ; attempt++) {
    let res;
    try {
      res = await fetchFn(url, options);
    } catch (err) {
      // Network error (reset, timeout): retry like a busy server.
      if (attempt >= retries) throw err;
    }
    if (res && (!RETRYABLE.has(res.status) || attempt >= retries)) return res;
    const wait = baseDelayMs * 2 ** attempt;
    console.error(`Gemini API ${res ? res.status : 'network error'}; retrying in ${wait / 1000}s`);
    await new Promise(r => setTimeout(r, wait));
  }
}

async function main() {
  const key = process.env.GEMINI_API_KEY;
  if (!key) {
    console.log('GEMINI_API_KEY is not set, so the Gemini review was skipped.');
    return;
  }
  const root = process.cwd();
  const diffFile = process.argv[2];
  const diff = diffFile ? fs.readFileSync(diffFile, 'utf8') : '';
  const files = listFiles(root).map(p => ({path: p, content: fs.readFileSync(path.join(root, p), 'utf8')}));
  const res = await postWithRetry(`${API}/${MODEL}:generateContent`, {
    method: 'POST',
    headers: {'Content-Type': 'application/json', 'x-goog-api-key': key},
    body: JSON.stringify(buildRequest(buildPrompt({files, diff}))),
  });
  const raw = await res.text();
  if (res.status === 429) {
    // An external limit, not a problem with the code: report it, don't fail.
    console.log(`# Gemini review skipped\n\nThe Gemini API key is over its quota (HTTP 429). ` +
      'The free tier allows 20 requests a day; the review runs again on the next push.');
    return;
  }
  if (!res.ok) throw new Error(`Gemini API ${res.status}: ${raw.slice(0, 500)}`);
  console.log(`# Gemini review (${MODEL}, thinking: ${THINKING_LEVEL})\n\n${extractText(JSON.parse(raw))}`);
}

module.exports = {listFiles, buildPrompt, buildRequest, extractText, postWithRetry, MAX_CHARS};

if (require.main === module) {
  main().catch(err => {
    console.error(err.message);
    process.exit(1);
  });
}
