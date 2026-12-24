# Changelog

## 2.1.0 — December 2026

- **A new phone never sees your history.** Every phone now has its own key and its own chat, with the laptop (needs Tonefer 1.17.0 there) and on the QR code this phone shows. A code connects one phone; the next one gets the next code
- **After updating the laptop, connect once more.** The old key was shared by every phone, so it no longer works. Your old history is still on the laptop and can be given back to your phone there
- **QR code:** what you send to everyone reaches the phones that are here, never someone who joins later. A private note to someone who has just left waits for them instead of going to everyone. *Remove* disconnects one person
- **Gallery shows everything on the phone** and its SD card: photos, videos, PDFs with their first page, documents, music, zips, apps and other files, with counts, search, sorting and *Select all*
- **Send → Files** has the same groups
- Scanning a new code on a phone that is still connected keeps its chat. A code that was already used says so
- Security: files in a room can only be downloaded by the phones they were sent to

## 2.0.0 — December 2026

- **Phone to phone, app to app.** Open Tonefer on both phones, on the same Wi‑Fi or hotspot: usernames appear by themselves. Tap one, they tap Accept once, and you're connected from then on
- **Everything lands in the gallery by itself.** 50 photos arrive as one transfer with one progress bar. Nothing to download one by one
- **New Send screen:** photos and videos by day or album, files, folders, installed apps, music and contacts, with *Select* and *Select all* everywhere. Optionally *Pack into one zip*
- **One list for everyone:** people and your laptop on the first screen, each with their own history, kept until you delete it
- **Interrupted transfers continue** from where they stopped
- **Pair a laptop by tapping it** (needs Tonefer 1.16.0 on the laptop). The code still works
- **Give Tonefer to a friend** (menu): they scan a code and install it from your phone, no internet
- Works on a hotspot without internet even when mobile data is on
- The QR code and web page stay for iPhones and phones without the app
- **Hide yourself** from people nearby in Settings. Search in apps, music, contacts and files. Delete received files from the chat
- Security: the page behind the QR code only runs its own scripts, received files are treated as what their name says, and names can't hide their real ending

## 1.13.0 — December 2026

- **Chats open at the newest message**, like WhatsApp, on the laptop chat and in Phone to phone. They stay at the bottom while photos load and messages arrive; scroll up and a round ↓ button counts what's new
- **Share to someone with no app:** *Share → Tonefer* from any app now asks *My laptop* or *Another phone (no app needed)*. The second starts Phone to phone and shows the code; they scan it with their camera
- **People tab** in Phone to phone: everyone who has joined, with what they sent and when you last saw them. Tap one for their page, send privately, or forget them
- **A folder for each person:** photos and files from other phones save to `Pictures/Tonefer/<name>` (Settings → *Phone to phone*)
- On the page other phones see: a People button groups what they received by who sent it, and **Save all** downloads one person's files as one zip

## 1.12.0 — December 2026

- **Phone to phone for many phones:** everyone who scans the code joins one room and sees each other at the top. Tap *Everyone* or one person to send privately; a lock shows on private messages
- **Names:** set yours in Settings → You. Other phones and the laptop see it next to what you send
- **Delete in the chat:** long-press or tap the bin. Delete for everyone (your own messages) or just for you
- **Guest codes:** a separate code for someone you don't want in the room. They only get a private chat with you, and *End* cuts them off
- **History is kept** between sessions, and the room code stays the same, so phones reconnect by themselves. *New room code* starts fresh
- **Received tab:** every photo and video other phones sent, in a grid, opening in the reels viewer
- **Gallery → Send** can go to the laptop or to the phones in Phone to phone
- **Settings:** keep messages for 1, 7 or 30 days or forever, let others delete their own messages, delete files along with messages, clear the history, and a Storage card showing what Tonefer uses
- Smoother chat: new messages slide in, nothing flickers, and a dropped download picks up where it stopped

## 1.11.0 — December 2026

- Pick your colours: Settings → Appearance → *Colours* offers **Moss**, **Klein** (ultramarine and marigold) and **Dusk** (plum, lilac and apricot), each in light and dark
- The Phone to phone page has the same choice under **?** → *Colours*

## 1.10.0 — December 2026

- New "Moss" look, matching the laptop app and the website: sage paper and pine ink by day, forest night with moonlight text, sage and a warm lantern amber after dark
- New app icon: moonlight arrows on deep pine
- The page other phones open in Phone to phone uses the same colours

## 1.9.0 — November 2026

- Phone to phone (menu → Phone to phone, or on the welcome screen): this phone shows a QR code, and any other phone, iPhone included, scans it with its camera and opens Tonefer in its browser. Notes, photos, files and whole folders go straight between the two phones over the hotspot, encrypted, with no laptop and no app on the other phone
- Big files go in chunks and are read in place, so a 4 GB video is not copied first. Folders are packed into one zip, photos and videos stored as they are
- Runs in the background with a notification showing the other phone and progress; Stop from the notification. It ends by itself after 15 minutes with nobody connected

## 1.8.0 — November 2026

- Reels-style viewer in the Gallery: swipe up for the next photo or video. The next and previous videos are prepared while you watch, so they start instantly; tap to pause
- Gallery → Files: documents, archives, music and APKs, newest first. Tap to open, long-press to select, send to the laptop or delete. Needs Android's "All files access"
- Release builds are now signed with Tonefer's own key, so future versions install over this one

## 1.7.0 — November 2026

- Gallery (menu → Gallery): every photo and video on the phone, newest first and grouped by day
- Instant viewer: swipe to move, double-tap or pinch to zoom, videos start as soon as they are on screen
- Delete from the viewer or select several with a long press. On Android 11 and newer, deleted items go to the system trash for 30 days
- Send to laptop straight from the Gallery

## 1.6.0 — November 2026

- One-tap updates: the app checks GitHub when opened, shows a banner when a new version is out, downloads it and opens Android's installer. Settings and pairing are kept
- Settings → Updates: turn the automatic check off, or check by hand

## 1.5.1 — November 2026

- Long transfers no longer stop when the screen turns off: the phone stays awake and the transfer runs as a foreground task with progress in the notification
- The screen stays on while a transfer is visible
- A dropped connection is retried for about five minutes instead of one
- When a transfer fails, the app now says why
- Sending a very large file to an old laptop version shows a message instead of running out of memory

## 1.5.0 — November 2026

- Cancel a transfer: tap ✕ on its progress row
- "Ask where to save" setting: Save opens the system dialog so you choose the folder and name
- Works with laptop guest sessions (Tonefer 1.6 on the laptop)

## 1.4.0 — November 2026

- Send a whole folder as a zip: Attach → Folder as zip. Sub-folders are kept
- Send several files as one zip (Attach → Files as one zip), or turn on "Share several files as one zip" in Settings for the share sheet
- No more 400 MB limit: files of any size move in small encrypted chunks, in both directions, without filling the phone's memory
- A chunk lost to a hotspot hiccup is sent again instead of failing the whole transfer
- Progress and speed for big downloads from the laptop
- Folders shared while the laptop is away are queued and sent as a zip when it's back

## 1.3.0 — November 2026

- New start-up animation built around speed: packets race from phone to laptop over a warp field that keeps accelerating, a live percentage meter, and a hyperjump into the app after five seconds
- "Developed & owned by K S Pankaj" on the start-up screen and in About
- Quieter background connection: no more "looking for your laptop" notification popping up. The notification only changes when the laptop connects, leaves or something is waiting to be sent
- Searching now happens around real use: opening Tonefer or sharing to it starts it, and it winds down about a minute after the laptop leaves (ten minutes when something is still waiting to be sent)
- Android no longer restarts the background connection on its own after closing it

## 1.2.0 — October 2026

- **Connect again** and **Scan pairing code again** in the menu and on the offline banner
- **Turn on hotspot** in the menu
- Looks the same as the phone web app: "?" help button in the top bar, plain background, the same empty state and dividers

## 1.1.1 — October 2026

- Sharp, square corners everywhere. Only the top bar keeps its rounded status pill and logo.

## 1.1.0 — October 2026

- New calmer look: soft rounded windows, filled message bubbles, teal and coral accents
- Five-second start-up screen
- Share while the laptop is away: items are queued, Tonefer opens the hotspot switch, and delivers automatically once the laptop joins
- "Turn on hotspot" button and queued-item count on the home screen, with notifications for queued and delivered items
- Answers speed tests started from the laptop, and shows live MB/s while sending
- "Soft" (default) and "Classic" window styles

## 1.0.0 — October 2026

First release.

- Pair with Tonefer on the laptop by scanning a QR code, or by pasting the pairing link
- Automatic discovery of the laptop over hotspot, USB tethering or Wi‑Fi
- Send notes, photos, videos and files; *Share → Tonefer* from any app
- Receive in the background, with notifications and a *Copy* action on notes
- Auto-save photos and files, auto-copy notes, and choose photo quality when sending
- Customisation: theme, text size, typeface, background, window style
- End-to-end encryption (XSalsa20‑Poly1305), compatible with the laptop app
