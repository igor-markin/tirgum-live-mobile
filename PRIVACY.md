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

If talks are not saved but their sound is recorded, the text is kept only beside the sound: deleting the sound deletes the
text file too.

The keys you press in a call: a button of the answering machine's menu is kept with its digit and its words («5: Operator»). A
key pressed on the keypad may be a digit of a code or of an identity number, so it is kept and shown as «•», in the
journal too.

While the phone is locked, the app shows only the call going on and its menu; everything else asks you to unlock the phone.

The first two switches are in Settings → Saving and recording, the journal's in Settings → More. Turning a switch off stops the writing; what was already written stays until you delete it.

Nothing goes to an Android backup or to a new phone in a transfer: the app forbids both (`allowBackup=false` and data
extraction rules that exclude everything). To take a talk to a new phone, share or save it first.

## Call log and contacts

With the call-log permission the app looks up the caller's name to label a call in its history. It reads the log at
the moment it shows the call; phone numbers are not stored by the app.

## The rights of the call sound

To hear a call the app starts a small process of its own through Android's Wireless debugging, with the rights of a
debugging shell. It works only on this phone and only for this app. It gives the app three rights that the app cannot ask for
in the usual way:

- `WRITE_SECURE_SETTINGS`: to switch Wireless debugging on for a moment and start the process again, after a restart of the phone;
- `ANSWER_PHONE_CALLS`: to answer a ringing call when you press «Answer with Tirgum»;
- `MANAGE_ONGOING_CALLS`: to know that a call began or ended, press keys in it, mute it, switch the loudspeaker and end it by the app's buttons.

To stop the process: Settings → Calls → "Stop the call sound". It does not start again until you turn the call sound on.

When the app switches Wireless debugging on by itself, it switches it off again as soon as the process runs; if the app was closed
in between, it does so at its next start.

The app asks you to leave USB debugging on: when both kinds of debugging are off, Android may stop the process. A computer connected by
cable gets no access until you allow it on the phone. If you no longer translate calls, switch USB debugging off.

To take the rights back: remove the device «Tirgum» in Wireless debugging and restart the phone, which stops the process; the three rights
go when the app is uninstalled.

## Sharing

The app sends nothing by itself. "Share text" and "Send journal" open Android's share
sheet, and only what you pick there leaves the phone.

"Report a problem" makes a letter on the phone and shows all of it before anything happens: your words, the app's version,
the Android version, the phone's model, the mode, the pack, the length of the last session, the number of phrases, the
errors and the memory, technical details of the phone (its settings that matter for the app, free space, heat) and the app's last events,
without words that were said. The phrases themselves, the name of the person you spoke with and the sound of the session are left out: each is
added only if you tick it, and the sound only if you recorded it. The sound has people's voices, so ask them first. The button opens the letter in your own
mail app, addressed to the author; you decide whether to send it. Of a long recording only the end goes into a letter: that copy lies in the
app's cache and is deleted with the talk or its sound, or a day later when the app starts.

## Deleting

Delete a talk, or only its sound, on its page in the history, or clear the app's storage in Android settings. Uninstalling removes the
app's folder. Recordings made by versions before 0.46.0 in `Recordings/HebrewLive` stay until you delete them. The
Mac's recordings are deleted on the Mac.

## Recording calls is your responsibility

The law on recording calls differs by country. In Israel a participant may record a call without telling the other
side; elsewhere you may need consent.
