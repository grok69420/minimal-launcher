# Politico decoded

Android app that tracks what India's central government changes, who it affects and why, starting with mining and defence.

The app holds no news. It fetches one locked file each day, checks who signed it, and opens it with a code the reader types once. Everything in `app/src/debug` is made up for tests and is not in the released app.

- `app/content-public-key.txt`: the public half of the key that signs the news. Nothing is released while it is empty.
- `tests/emulator-test.sh`: the virtual-phone test every build must pass.
