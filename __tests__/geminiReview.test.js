const path = require('path');
const {
  listFiles,
  buildPrompt,
  buildRequest,
  extractText,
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
