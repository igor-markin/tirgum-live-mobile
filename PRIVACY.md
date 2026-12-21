# Privacy and data flow (Android)

## What runs where

Tirgum runs on the owner's own devices: the phone and the owner's Mac. There is no cloud recognition or
translation, no account, no analytics and no crash reporting.

- The phone captures the audio of a session (the other side of a call, or the microphone) and sends it, as 16 kHz
  PCM, to the Tirgum core server on the owner's Mac over Tailscale (WebSocket over TLS, only inside the owner's
  tailnet; the Mac lets in only the logins on its allow list).
- The Mac recognizes and translates the speech and sends the Hebrew and the Russian text back. It keeps a recording and
  a transcript of every session on the Mac.
- With «На телефоне» (0.55.0) the phone recognizes and translates by itself: no audio and no text leave it, and no
  recording is kept. The translation packs are downloaded once, from
  Mozilla's server and from Hugging Face (the model of Accurate); over Wi-Fi only, unless you choose mobile data.
- While the Mac is unreachable, the phone throws the audio away; nothing is queued or sent anywhere else.
- The app only shows text: it plays nothing into a call and sends no voice anywhere but to the Mac.

## What the app keeps on the phone

| What | Where | When |
| --- | --- | --- |
| The history: transcripts and translations of each call or microphone session | the app's private folder (`files/history`) | every session with text |
| The journal (events, no audio) | the app's folder (`files/logs`) | always |
| «Проверить микрофоны»: WAV recordings of each microphone and their levels | the app's folder (`files/mic_check`) | only while the owner records, from «Записать» to «Стоп», 10 minutes at most; kept until «Удалить записи» |

Since 0.46.0 the phone records no sound of a session: the Mac keeps the recordings.

Nothing is backed up by Android (`allowBackup=false`).

## Call log and contacts

With the call-log permission the app looks up the caller's name to label a call in its history. It reads the log at
the moment it shows the call; phone numbers are not stored by the app.

## Sharing

Besides the audio to the Mac, the app sends nothing by itself. "Share text" and "Send journal" open Android's share
sheet, and only what you pick there leaves the phone.

## Deleting

Delete a call from the history in the app, or clear the app's storage in Android settings. Uninstalling removes the
app's folder. Recordings made by versions before 0.46.0 in `Recordings/HebrewLive` stay until you delete them. The
Mac's recordings are deleted on the Mac.

## Recording calls is your responsibility

The law on recording calls differs by country. In Israel a participant may record a call without telling the other
side; elsewhere you may need consent.
