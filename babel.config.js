module.exports = {
  presets: ['module:@react-native/babel-preset'],
  // Compiles gesture and animation callbacks to run on the UI thread.
  // Must stay the last plugin.
  plugins: ['react-native-worklets/plugin'],
};
