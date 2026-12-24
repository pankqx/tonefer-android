# Nearby: app to app

How two Tonefer apps find each other and send files with no laptop, QR code or web page.
Code: `nearby/NearbyCore.java` (plain Java, tested in `NearbyTest.kt`). The laptop speaks steps 1
and 2 too (`nearby.py` in pankqx/tonefer).

## 1. Finding

Every 2 seconds, while Tonefer is open, the app broadcasts one UDP packet to port 8767 on each local
network: `{"t":"tonefer","v":1,"id","name","kind":"phone"|"laptop","port"}`. Some hotspots drop
broadcasts, so it also asks every address on the network with `POST /n/who` (port 8766 for phones,
8765 for laptops). Only the username, a random id and the port are visible to others.

## 2. Connecting (once per person)

A asks, B is asked. Both make a one-time X25519 key pair.

| Step | From A | B answers |
|---|---|---|
| `/n/hello` | id, name, `commit = SHA-512("tonefer-commit" ‖ pubA ‖ nonceA)` | pubB, nonceB |
| `/n/reveal` | pubA, nonceA | B checks the commit and shows *Accept?* |
| `/n/answer` | asked every 0.7 s | `wait`, `no`, or `yes` with a sealed box |

- Shared key = first 32 bytes of `SHA-512("tonefer-nearby" ‖ X25519 ‖ pubA ‖ pubB)`.
- Both screens show `SHA-512("tonefer-code" ‖ pubA ‖ pubB ‖ nonceA ‖ nonceB) mod 10000`. Someone in the
  middle would have to use different keys on each side, so the numbers would differ. Because A commits
  first, they can't search for keys that happen to match.
- A laptop puts a new key, made for this phone only, in the sealed `yes`. After that the phone uses the normal
  laptop protocol. It starts with an empty chat and never sees other phones' messages.

## 3. Talking

Requests carry `X-Tonefer-Id`. Bodies are sealed with NaCl secretbox. Each direction has its own key,
`SHA-512("tonefer-way" ‖ key ‖ sender id)[:32]`, so a message can't be bounced back. Each request
has a random `q` that must come back inside the sealed reply.

| Path | Inside |
|---|---|
| `/n/ping` | nothing; answers only if the other side still knows you |
| `/n/text` | `mid`, `text`. A repeated `mid` is ignored |
| `/n/offer` | `batch`, `label`, `count`, `total`. Refused if there isn't enough space |
| `/n/have` | `batch`, `index` → `have` (bytes already there), `done` |
| `/n/file` | a stream of frames, below |
| `/n/end` | `batch`, `ok` |

A file is a sealed description, then sealed frames of up to 1 MiB, each with its length in front. Inside
every frame: 16-byte stream id, 4-byte counter, 1-byte *last* flag, data. Frames can't be dropped,
reordered or mixed between files unnoticed. After a dropped connection the sender asks `/n/have` and
carries on from that byte, for up to five minutes.

Received files are written straight into the gallery or Downloads, hidden until they are complete.

## Details that matter

- If two people ask each other in the same moment, the phone with the smaller id wins and the other
  question is refused with `crossed`, so both end up with one key.
- Requests carrying `Origin` or `Sec-Fetch-Site` are dropped: those come from web pages, not the app.
- What a received file is gets decided by its name's ending on the receiving phone, never by what the
  sender claims. Names lose path parts and invisible characters.
- A declined phone is ignored for a minute. At most three can wait for an answer at once.
