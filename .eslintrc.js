module.exports = {
  root: true,
  extends: '@react-native',
  rules: {
    curly: 'off',
    // eslint-plugin-prettier 4 cannot load prettier 3; formatting is not linted.
    'prettier/prettier': 'off',
    'react-native/no-inline-styles': 'off',
  },
};
