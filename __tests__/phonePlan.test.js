import {spawnSync} from 'child_process';

// Which phone tests a pull request gets for the files it changes.
const plan = (...files) => {
  const run = spawnSync('python3', ['.github/scripts/plan_device_tests.py'], {input: files.join('\n'), encoding: 'utf8'});
  expect(run.stderr).toBe('');
  return JSON.parse(run.stdout).map(({api, part}) => `${api} ${part}`);
};

test('tests that run on the computer and texts need no phone', () => {
  expect(plan('__tests__/modes.test.js', '__tests__/shared/blocking-cases.json', 'jest.setup.js',
    'README.md', 'docs/notes.md', 'android/app/src/test/java/com/minimallauncher/service/FocusRulesTest.kt')).toEqual([]);
});

test('a file nobody thought of runs everything', () => {
  const all = plan('something/new.xyz', '__tests__/modes.test.js');
  expect(all).toEqual(plan(''));
  [29, 31, 33, 34, 35].forEach(api => {
    expect(all).toContain(`${api} blocking`);
    expect(all).toContain(`${api} rest`);
  });
  ['29 large-text', '35 small', '35 landscape', '29 permissions'].forEach(part => expect(all).toContain(part));
});

test('changed colours are looked at once, on the newest phone', () => {
  expect(plan('android/app/src/main/res/values/colors.xml')).toEqual(['35 colours']);
});
