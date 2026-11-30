import {pickFavourites} from '../src/utils/favourites';

const app = (packageName, appName) => ({packageName, appName});
const apps = [
  app('a.notes', 'Notes'),
  app('com.google.android.apps.maps', 'Maps'),
  app('com.google.android.dialer', 'Phone'),
  app('x.social', 'Social'),
  app('z.zen', 'Zen'),
];

test('prefers installed essentials, then fills with unblocked apps', () => {
  const favs = pickFavourites(apps, new Set(['x.social']));
  expect(favs.map(a => a.appName)).toEqual(['Phone', 'Maps', 'Notes', 'Zen']);
});

test('never shows a blocked app on home', () => {
  const favs = pickFavourites(apps, new Set(['com.google.android.dialer']));
  expect(favs.map(a => a.appName)).not.toContain('Phone');
});

test('handles fewer apps than slots', () => {
  expect(pickFavourites([app('a', 'A')], new Set())).toHaveLength(1);
});
