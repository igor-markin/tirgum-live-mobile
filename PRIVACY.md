# Privacy and data flow (Android)

## What runs where

Tirgum recognizes and translates speech on the phone itself. No audio and no text leave the phone. There is no
account, no server of ours, no analytics and no crash reporting.

- The app uses the internet for one thing: to download the translation packs, once, from Mozilla's server and from
  Hugging Face (the model of Accurate). Over Wi-Fi only, unless you allow mobile data for that download.
- The app only shows text: it plays nothing into a call.
- Builds made with `-PmacMode=true` can also use a Mac of the same owner. Only then the phone sends the session's audio
  (16 kHz PCM) to the Tirgum core server on that Mac, over Tailscale (WebSocket over TLS, only inside the owner's
  tailnet), and the Mac keeps a recording and a transcript. The released app has this switched off.

## What the app keeps on the phone

By default, nothing of what was said. The text of a session is held in memory and is gone when the app closes.

| What | Where | When |
| --- | --- | --- |
| The settings, your own words and the downloaded packs | the app's private folder | always |
| The history: Hebrew and translation of each session | the app's private folder (`files/history`) | only while «Save talks on the phone» is on; off by default |
| The recordings: the sound of each session (a call: both sides), with its Hebrew and translation | the app's private folder (`files/recordings`, `files/history`) | only while «Record the sound of talks» is on; off by default |
| The journal: what the app did and its errors, without the words that were said | the app's folder (`files/logs`) | only while «Keep a journal» is on; off by default |

While the journal is off, the last 400 events, also without words, are held in memory for a problem report.
The recordings stay until you delete them; over 2 GB the app says so. Other apps cannot read them: a recording leaves
the app only when you press «Save» (a copy in Recordings/Tirgum) or «Share».

Turning a switch off stops the writing; what was already written stays until you delete it.

Nothing is backed up by Android (`allowBackup=false`).

## Call log and contacts

With the call-log permission the app looks up the caller's name to label a call in its history. It reads the log at
the moment it shows the call; phone numbers are not stored by the app.

## Sharing

The app sends nothing by itself. "Share text" and "Send journal" open Android's share
sheet, and only what you pick there leaves the phone.

"Report a problem" makes a letter on the phone and shows all of it before anything happens: your words, the app's version,
the Android version, the phone's model, the mode, the pack, the length of the last session, the number of phrases, the
errors and the memory. The phrases themselves, the name of the person you spoke with and the sound of the session are left out: each is
added only if you tick it, and the sound only if you recorded it. The sound has people's voices, so ask them first. The button opens the letter in your own
mail app, addressed to the author; you decide whether to send it.

## Deleting

Delete a talk, or only its sound, on its page in the history, or clear the app's storage in Android settings. Uninstalling removes the
app's folder. Recordings made by versions before 0.46.0 in `Recordings/HebrewLive` stay until you delete them. The
Mac's recordings are deleted on the Mac.

## Recording calls is your responsibility

The law on recording calls differs by country. In Israel a participant may record a call without telling the other
side; elsewhere you may need consent.
