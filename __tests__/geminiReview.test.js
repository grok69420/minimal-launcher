const path = require('path');
const {
  listFiles,
  buildPrompt,
  buildRequest,
  extractText,
  postWithRetry,
  MAX_CHARS,
} = require('../.github/scripts/gemini-review');

const root = path.join(__dirname, '..');

test('sends app source but never keystores, lock files or node_modules', () => {
  const files = listFiles(root);
  expect(files).toContain('App.js');
  expect(files).toContain('android/app/src/main/AndroidManifest.xml');
  expect(files.some(f => f.includes('node_modules'))).toBe(false);
  expect(files.some(f => /keystore|package-lock/.test(f))).toBe(false);
});

test('asks for the medium thinking level by default', () => {
  const req = buildRequest('hi');
  expect(req.generationConfig.thinkingConfig.thinkingLevel).toBe('medium');
  expect(req.contents[0].parts[0].text).toBe('hi');
});

test('puts the diff first and stays under the size cap', () => {
  const big = 'x'.repeat(MAX_CHARS);
  const prompt = buildPrompt({
    diff: '+added line',
    files: [{path: 'a.js', content: 'a'}, {path: 'b.js', content: big}],
  });
  expect(prompt.indexOf('+added line')).toBeLessThan(prompt.indexOf('File: a.js'));
  expect(prompt).not.toContain('File: b.js');
  expect(prompt).toContain('Further files omitted');
});

test('drops thought parts and fails loudly on an empty answer', () => {
  const text = extractText({
    candidates: [{content: {parts: [{thought: true, text: 'thinking'}, {text: 'Review'}]}}],
  });
  expect(text).toBe('Review');
  expect(() => extractText({candidates: []})).toThrow(/no text/);
});

test('retries when Gemini is busy, but not on other errors', async () => {
  jest.spyOn(console, 'error').mockImplementation(() => {});
  const busyThenOk = jest
    .fn()
    .mockResolvedValueOnce({status: 503})
    .mockResolvedValueOnce({status: 429})
    .mockResolvedValueOnce({status: 200});
  const res = await postWithRetry('u', {}, {fetchFn: busyThenOk, baseDelayMs: 1});
  expect(res.status).toBe(200);
  expect(busyThenOk).toHaveBeenCalledTimes(3);

  const badKey = jest.fn().mockResolvedValue({status: 400});
  expect((await postWithRetry('u', {}, {fetchFn: badKey, baseDelayMs: 1})).status).toBe(400);
  expect(badKey).toHaveBeenCalledTimes(1);

  const alwaysBusy = jest.fn().mockResolvedValue({status: 503});
  await postWithRetry('u', {}, {fetchFn: alwaysBusy, retries: 2, baseDelayMs: 1});
  expect(alwaysBusy).toHaveBeenCalledTimes(3);
  console.error.mockRestore();
});
