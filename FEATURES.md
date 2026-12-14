# GGgram 1.0 — Feature plan

Author: 777GDONLINE

This document records the requested product scope. It is a plan, not a claim that these features are already implemented.

## Requested features

1. Faster file downloads: download queue, per-file progress, pause/resume where supported by Telegram's client APIs, and clear download controls. Do not claim network speeds beyond what the connection and Telegram servers allow.
2. GGgram Plus (local extras): locally implemented client customization and convenience features. It must not unlock paid Telegram Premium server entitlements or impersonate an active Premium subscription.
3. Custom colors: allow a user-entered HEX color for supported interface accents, with validation and a reset option.
4. Privacy presentation: hide the phone number and username in GGgram's own interface where practical. Explain that local hiding does not remove server-side account data or override Telegram privacy settings.
5. Animated sticker creator: provide an in-app editor/export flow using supported sticker formats. Publishing must use Telegram's supported sticker-set mechanisms; no claim that server publication can bypass Telegram requirements.
6. App icon: provide selectable launcher icon variants and, where Android permits, a user-selected image. Explain launcher/device limitations.
7. Fonts: provide bundled font choices and optional user-imported font files, with validation and a reset option.
8. Favorites / Saved Messages: add a clearly accessible GGgram shortcut to Telegram's existing Saved Messages ("Избранное") chat, preserving Telegram cloud sync and compatibility with the user's other Telegram clients. Do not create a separate incompatible storage system.

## Technical and policy boundaries

- GGgram is intended to be a modified Telegram Android client, not a standalone mockup.
- Use the upstream project's license and preserve all required copyright and license notices.
- Do not use another developer's API credentials. Configure GGgram's own API credentials as repository Actions secrets when available; never commit secrets.
- Do not promise features that the Telegram API, Android version, launcher, or upstream client cannot support.
- Do not implement features whose purpose is to bypass Telegram Premium payment or defeat server-side privacy/security controls.
- Treat each feature as a separate milestone with tests and a successful Android build before calling it complete.

## Suggested implementation order

1. Verify and import the official Telegram Android source and its exact current build instructions.
2. Establish a reproducible GitHub Actions Android build.
3. Add GGgram branding and theme color customization.
4. Add Favorites / Saved Messages shortcut.
5. Add font selection and launcher icon options.
6. Improve download controls.
7. Add privacy display preferences.
8. Build the sticker editor/export flow.
9. Add GGgram Plus as a clearly labeled collection of local client features.
