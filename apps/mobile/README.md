# MEDISENTRIA phone app (demonstration)

A small phone app for people who report and follow disease cases. A person signs in, sees the main figures, reads case signals and notifications, and reports a case, even without a connection. It is in English and French, and is built with Expo SDK 58 and React Native from one code base for Android and iPhone.

**It is for demonstration only.** It talks to `https://demo.medisentria.com`, which holds invented data. Anyone can sign in as one of three invented people, without a password. Never enter details of a real person. It has not been formally accepted, it is not for use in care or real surveillance, and it closes none of the national release gates.

## Run it

You need Node.js 22.13 or later (22 or 24). In this folder:

```
npm ci
npm start
```

`npm start` runs Expo's development server for a phone or an emulator. The app needs a build of its own, because the encrypted database is not part of the general Expo Go app.

To see it in a browser on a computer:

```
npm run web
node dev/preview.mjs dist
```

Then open `http://127.0.0.1:4631`. This preview relays to the **live demonstration**, so a report sent from it really arrives there. It is for development: it keeps everything in the page's memory, without encryption, and forgets it on reload.

## Test it

| Command | What it checks |
|---|---|
| `npm run typecheck` | The code's types |
| `npm test` | The rules with no screen: checks on a report, dates, the sign-in reply |
| `npm run web`, then `npm run e2e` | A walk through every screen in a browser, with accessibility checks (axe) |

The walk-through does not use the live demonstration. `e2e/mock.mjs` is a small stand-in on your own computer, with invented data, and any request to another address fails the test. It uses the website's Playwright and axe, so run `npm ci` once in `apps/web` first, then `npx playwright install chromium` there.

Settings, all optional:

| Setting | Meaning |
|---|---|
| `E2E_DIST` | Folder of the exported app, if not `dist` |
| `E2E_PORT` | Port to use, if not 4661 |
| `E2E_OUTPUT` | Folder for pictures of failures |
| `PW_CHROMIUM` | An installed Chrome to use instead of Playwright's own |

`.github/workflows/mobile-ci.yml` runs the same checks on every pull request that changes this folder. It has no secrets, signs nothing and deploys nothing.

## Build the Android file

Built on Linux with Node 22, JDK 17 or newer, and these Android SDK parts: platform 37.0, build tools 37.0.0, NDK 27.1.12297006, CMake 3.22.1. Allow 9 GB of memory and about 15 minutes.

```
npm ci
npx expo prebuild --platform android --clean --no-install
cd android && ./gradlew --no-daemon assembleRelease -PreactNativeArchitectures=armeabi-v7a,arm64-v8a
```

The file appears at `android/app/build/outputs/apk/release/app-release.apk`. Expo signs it with a public test key, so it must be signed again before anyone receives it. Do that separately from the build, where only this step can read the key:

```
zipalign -c -P 16 4 app-release.apk
apksigner sign --ks <key file> --ks-key-alias medisentria --ks-pass file:<password file> --out medisentria-demo.apk app-release.apk
apksigner verify --print-certs medisentria-demo.apk
```

Every update must be signed with the same key and have a higher `versionCode` in `app.json`; without the key, people must uninstall the app and lose unsent reports. Publish the notices beside the app each time: `node dev/notices.mjs medisentria-demo-licences.txt`.

Never put a signing key or its password in the repository. An iPhone build is not described because none has been made.

## What the phone keeps, and how it is protected

| What | Where | When it is removed |
|---|---|---|
| Who is signed in, and the session (30 minutes on the demonstration) | The phone's own key store (Android Keystore, iOS Keychain) | At sign-out, or when the app finds that it has ended |
| Reports not yet sent | Encrypted database (SQLCipher) | When sent or deleted. They stay after sign-out, for the same person only |
| The last lists, cases and figures read | The same encrypted database | At sign-out; anything older than 7 days also goes the next time the app opens its database |
| The chosen language | The phone's key store | When the app is removed |

- The database key is random, made on the phone, and held only in the key store. If a build lacks encryption, the app refuses to store anything.
- Android's backup is turned off for the app, and unencrypted connections are refused.
- If the phone loses that key (for example after its lock is reset), what was kept can no longer be read. The app starts a new database, leaves the old file unread, and tells the person that unsent reports could not be recovered.
- When a session ends by itself, the last lists read stay, encrypted, until that person signs in again and signs out, or the 7 days pass. Sign out before handing the phone to someone else.
- Signing out clears the phone. It does not cancel the session on the server, which ends when its time is up.
- The app has no PIN or fingerprint lock of its own and does not block screenshots. It relies on the phone's own lock.

## Without a connection

**Works:** reading the lists, cases and figures already opened on this phone, with a notice saying when they were read; filling in a report and saving it, once the list of diseases has been read; opening the app again while the session is still valid.

**Deliberately does not:**

- **Sending by itself.** A saved report leaves the phone only when the person taps "Send now". Nothing is sent in the background when the connection returns.
- **Signing in.** This always needs the server.
- **Guessing.** A list that was never read is not shown as empty; the app says the server cannot be reached.

Leaving a form with something unsaved in it asks first. Each report gets its identifier when the form is opened and keeps it. If the reply to a report is lost, sending the same report again does not make a second case. If the server refuses a report, the reason is shown and the report stays on the phone.

## What a national installation must change

This app cannot be handed to a health authority as it is. At least:

1. **Its own server.** The address is fixed in `src/config.ts`. Each country needs its own build, name and app identifier, pointing to its own installation.
2. **Real sign-in.** Remove the list of invented people. Open the organisation's identity provider in the phone's own browser (authorization code with PKCE), with its passwords, second step and account closure. The app must never ask for a password. The return address and app identity must be registered with that provider.
3. **Managed phones.** Use device management to require a screen lock and updates, to install the app, and to erase a lost phone. Decide whether personal phones are allowed.
4. **Signing and distribution.** The authority decides who holds the signing key and how the app and its updates reach phones.
5. **Rules on data.** Decide how long data may stay on a phone, and whether an ended session should also clear what was read.
6. **Remove the demonstration notices**, and complete a security review and trials with real users before any real data.

## Not verified on real phones

The automated checks run in a desktop browser at phone size. They do **not** show that the following work:

- the encrypted database and the key store: the browser preview replaces them with memory, so no automated test covers them;
- closing and reopening the app, with or without a connection, and keeping reports through an app update or a phone restart;
- sign-in against the server from the phone itself, which does not go through the preview's relay;
- the Android back button, keyboard, screen notch, rotation, large text, and screen readers (TalkBack, VoiceOver);
- weak or changing mobile networks, battery use, and older or low-memory phones;
- anything on an iPhone.

Record the phone model, system version and result here when any of these is tried.
