import {Alert} from 'react-native';
import {askAccessibility, askNotificationAccess} from '../src/utils/disclosures';
import {openAccessibilitySettings, openNotificationAccessSettings} from '../src/utils/nativeApi';

jest.mock('../src/utils/nativeApi', () => ({
  openAccessibilitySettings: jest.fn(() => Promise.resolve()),
  openNotificationAccessSettings: jest.fn(() => Promise.resolve()),
}));

// Google Play: settings may only open after the user taps "Agree" on the disclosure.
describe.each([
  ['accessibility', askAccessibility, openAccessibilitySettings],
  ['notification access', askNotificationAccess, openNotificationAccessSettings],
])('%s disclosure', (_name, ask, open) => {
  beforeEach(() => {
    jest.clearAllMocks();
    jest.spyOn(Alert, 'alert').mockImplementation(() => {});
  });

  it('shows the disclosure without opening settings', () => {
    ask('test');
    expect(Alert.alert).toHaveBeenCalledTimes(1);
    expect(open).not.toHaveBeenCalled();
    const [, message, buttons] = Alert.alert.mock.calls[0];
    expect(message).toMatch(/never sent|not stored|Nothing it reads/);
    expect(buttons.map(b => b.text)).toEqual(['Not now', 'Agree']);
  });

  it('opens settings only after Agree', () => {
    ask('test');
    const buttons = Alert.alert.mock.calls[0][2];
    expect(buttons[0].onPress).toBeUndefined();
    buttons[1].onPress();
    expect(open).toHaveBeenCalledTimes(1);
  });
});
