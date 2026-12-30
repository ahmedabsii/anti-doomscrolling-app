# Publishing Sip

Only the account owner can do the steps marked **You**.

1. **You:** create a separate email for Sip, then a personal Play Console account (US$25). Use your real identity details, and "Sip" as the developer name.
2. **You:** invite at least 12 testers, ideally 15 to 18, using the message below.
3. Fill `[DATE]`, `[DEVELOPER NAME]` and `[CONTACT EMAIL]` in `privacy-policy.html`, then publish it at a public link.
4. **You:** create the app, and fill the forms from `listing.md` and `console-answers.md`.
5. **You:** upload the signed `.aab` to a closed test and send testers the opt-in link.
6. Keep 12 or more testers opted in for 14 days in a row. Ask what they used, what confused them, and what they'd change. Write it down: Google asks.
7. **You:** apply for production, then release.

## Signing key

You make this once, and choose the password yourself. Run this in the project folder:

```bash
keytool -genkeypair -v -keystore sip-upload.jks -alias sip -keyalg RSA -keysize 4096 -validity 10000
```

It asks for a name and place. These go into the key's certificate, so you can enter "Sip" and leave the rest blank.

Then create `keystore.properties` in the same folder, with your password in both places:

```
storeFile=sip-upload.jks
storePassword=
keyAlias=sip
keyPassword=
```

Build the file to upload, which lands in `app/build/outputs/bundle/release/`:

```bash
./gradlew :app:bundleRelease
```

Git ignores both files. Never share them, and keep a copy of both somewhere other than this computer. Raise `versionCode` in `app/build.gradle.kts` for every upload.

## Message for testers

> Hi! I made Sip, a free Android app that helps you scroll less: short sessions, then a calm rest. Before it can go public, Google needs at least 12 people to test it for 14 days. Could you help?
>
> Send me the Google account email you use on your phone and I'll send a link. Please keep it installed and stay in the test for the full 14 days, use it with one or two apps, and tell me anything that annoys you. It has no ads and no internet access, so your data stays on your phone.
