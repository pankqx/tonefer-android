# AGENTS.md: Tonefer for Android

Instructions for AI coding agents (Claude Code, Codex, Cursor, Copilot and others) working in this repository. People can read it too.

## What this is
The Android companion to Tonefer: private, offline, end-to-end encrypted transfer of notes, photos and files between phone and laptop over the local network.

## Stack
Kotlin, Android Gradle (Kotlin DSL). CI in `.github/workflows`.

## Run it
```bash
./gradlew assembleDebug    # debug APK in app/build/outputs/apk/
./gradlew test
```

## Deploy
APK builds through GitHub Actions; see README and CHANGELOG.md.

## Layout
- `.github/`: GitHub Actions (build / deploy)
- `app/`: app module / source
- `docs/`: documentation and notes
- `licenses/`: third-party licences
- `scripts/`: helper scripts

## Project rules
- The wire protocol must stay compatible with the desktop app in pankqx/tonefer. Change both together.
- Never add cloud services, accounts or analytics: the product promise is offline and private (see PRIVACY.md).

## Owner rules (same in every one of Pankaj's repos)

### Git identity: hard rule
- Author every commit as the owner only:
  ```bash
  git config user.name "pankqx"
  git config user.email "pankqx@gmail.com"
  ```
- Never commit with `17rhytms@gmail.com` or any other email.
- No `Co-Authored-By` lines, no "Generated with ..." lines, no AI or tool names and no session links in commit messages, PR titles or PR descriptions.
- Small commits with plain messages that say what changed. Never push a broken build to `main`.

### Safety
- Never commit secrets: `.env` files, API keys, tokens, service-role keys, passwords. Keep `.env.example` (if any) up to date with the names only.
- Do not commit `node_modules/`, build output, caches or editor junk.
- Do not add a dependency without saying what it does and why it is needed.

### Working with Pankaj
- Pankaj rebuilds and extends these projects himself with his private build guides. When he asks how something works or asks for help with a step, explain it in plain English and give a hint first. Write the full solution only when he asks for it.
- Prefer readable code over clever code. Add a short comment where the reason is not obvious.
- Update the README when setup or behaviour changes.
