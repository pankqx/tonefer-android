# Privacy Policy — Tonefer for Android

_Last updated: October 2026_

Tonefer moves notes, photos and files between your phone and your own laptop. It is designed so that **nobody else, including the developer, ever receives your data.**

## What Tonefer collects

**Nothing.** Tonefer has no servers, accounts, analytics, advertising or crash reporting.

## How your data moves

- While Tonefer is open, other devices on the same Wi‑Fi or hotspot can see your username. They can't send you anything until you accept them.
- Data travels only between your phone and the laptop or phones you connected, over a network you control: the phone's hotspot, USB tethering or a shared Wi‑Fi network.
- Every note and file is encrypted end to end with XSalsa20‑Poly1305 using a 256‑bit key. Every phone has its own key, created on your laptop and shared only through the QR code you scan or when you press Accept. A phone sees only its own chat.
- Received files are kept in the app's private storage, and in your gallery or Downloads folder only if you turn on auto-save or tap Save.

## Permissions

| Permission | Why |
|---|---|
| Camera | Scanning the pairing QR code. Images are processed on the device and not stored. |
| Network access, Wi‑Fi state | Finding and talking to your laptop and people nearby on the local network. |
| Music, contacts | Only when you open those tabs in Send. Only what you pick is sent. |
| List of apps | Showing your installed apps in Send → Apps. It never leaves the phone. |
| Notifications | Telling you when something arrives (optional). |
| Foreground service (connected device) | Staying connected to your laptop in the background (optional, Settings → Connection). |

## Your control

- **Unpair** (Settings → Connection) deletes the pairing key from the phone.
- **Clear cache** (Settings → Storage) deletes received files from the app's storage.
- The pairing key is excluded from Android cloud backups and device transfers.

## Gallery

The Gallery reads the list of photos and videos on your phone to show them to you. This needs Android's photos and videos permission. PDFs, documents and other files are listed only if you turn on *All files access*. Nothing is uploaded or sent anywhere unless you press Send.

## Update check

When you open the app, Tonefer asks GitHub which version is newest, and downloads the new version from GitHub if you tap Update. This is the only time the app uses the internet. No personal data, identifiers or transfer contents are sent; GitHub sees your IP address, as any website does. You can turn the automatic check off in Settings → Updates.

## Contact

Tonefer is developed and owned by K S Pankaj. Questions: open an issue on the project's GitHub repository.
