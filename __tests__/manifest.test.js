import fs from 'fs';
import path from 'path';

const manifest = fs.readFileSync(
  path.join(__dirname, '../android/app/src/main/AndroidManifest.xml'),
  'utf8',
);

// Clock apps guard ACTION_SHOW_ALARMS with this permission. Without it, tapping
// the clock on home did nothing and threw a SecurityException.
test('the launcher may open the alarms screen of the default clock app', () => {
  expect(manifest).toContain(
    '<uses-permission android:name="com.android.alarm.permission.SET_ALARM" />',
  );
});
