# Tirgum Live for Android (trial build)

The phone app of [Tirgum Live](https://github.com/igor-markin/tirgum-live): live Hebrew-to-Russian text for conversations nearby and, for those who set it up, phone calls. Everything runs on the phone: no cloud, no account. The interface is in Russian and English; the translation is into Russian.

<!-- DEMO: put the 60–90 s live call video here when it is recorded -->

The first page is the translation itself (`ui/CardsScreen.kt`): one line about what the app does now, a card for
each phrase (Hebrew small on top, Russian large; a draft in italics and marked «⋯ черновик», a done one «✓ готово»), and
three buttons: settings, pause, report a problem. Two modes (see [The phone mode](#the-phone-mode-phoneenginekt)),
of which only a build with `-PspeakerCall` offers Accurate; elsewhere it has no switch and no pack on the screens
(`AppState.exactOffered`), its code stays:

- ⚡ Fast: Mozilla's Bergamot gives the draft and the final text at once.
- 🎯 Accurate: the same drafts, then Gemma 4 E4B (LiteRT-LM, on the CPU) writes the final text of each phrase a few seconds
  later. It needs a phone with 12 GB of memory. A phrase it is late with, or answers badly, keeps Bergamot's text.

Where Accurate is offered, a saved talk has «Улучшить перевод» (`Improve.kt`): the same model translates its Hebrew once more, phrase
by phrase, with no time limit. The first translation stays in the talk's file (`ru`), the new one goes beside it (`ru2`) and is what the
screen, the text and the subtitles show. It works with the screen off, stops for a session, heat or lack of memory, and goes on
from where it stopped.

The models come as two packs (`Packs.kt`): Standard (Bergamot, 69 MB) and Full (Bergamot and Gemma, 3.56 GB). A download
uses an unmetered network only, unless the user allows mobile data, checks the free space first, goes on from its place
after a break, and checks each file's SHA-256.

The beta gives text. It has no voice of its own: the Silero voice of the Mac is licensed for non-commercial use only and is not in
the app. The phone's own Russian voice can read the translation aloud (off by default).

The Mac mode is hidden in the public build; `-PmacMode=true` builds the app with it. There the phone captures
the audio and the Tirgum core server on the owner's Mac does the rest:

```text
call audio (shell process) ─┐
                            ├─► 16 kHz PCM over a WebSocket (wss, Tailscale) ─► Tirgum core on the Mac
microphone (+20 dB, limiter)┘                                                  recognizes and translates
                                                                                       │
screen of the call / microphone ◄── {"t":"partial"} Hebrew heard so far + draft Russian ◄┘
                                     {"t":"card"} a closed phrase's draft
history                              {"t":"final"} a phrase: Hebrew + Russian (replaces its draft)
```

Since 0.56.0 «Микрофон» can ask Android to listen away from the owner («Слушать собеседника») or with the back microphone, and
«Звуковая лаборатория» → «Проверить микрофоны» records each built-in microphone without processing and as the app records,
from «Записать» to «Стоп», shows the length and the speech over the background in dB, and says which input Android opened
(`MicCheck.kt`). «Записать все сразу» records the microphones as the channels of one 48 kHz record, for a fair comparison. Each recording is a WAV in `files/mic_check` with a line in its `log.jsonl`:
`adb pull /sdcard/Android/data/io.github.igor_markin.tirgumlive/files/mic_check`.

The app plays nothing into a call. The translation is text; the phone's own Russian voice reads it aloud to you only if you turn that on, for one talk at a time.

## The Mac link (`MacLink.kt`)

- The address is a build property (`-PmacUrl=wss://<mac>.<tailnet>.ts.net:8770/ws`). It is kept out of the
  repository and can be changed on the screen «Перевод на Маке». Tailscale Serve terminates TLS on the tailnet and
  lets in only the logins on the Mac's allow list.
- Protocol (the docstring of `core/server.py` in igor-markin/tirgum-live):
  - phone to Mac: `hello` (device, mode `call` or `meeting`, `other_gender` `"f"`, `"m"` or null), `gender` (the same
    when the owner changes it), binary PCM frames of 100 ms, and `ping`;
  - Mac to phone: `ready`, `busy`, `hb` once a second, `pong`, `partial` (`he`, and the draft `ru`), `card` (`id`,
    `he`, `ru`, `closed`, `final`), `final` (`id`, `he`, `ru`, times) and `err`.
- Drafts (0.39.0): the open phrase shows its Hebrew and, under it, its draft Russian (`partial.ru`, marked ✎); a closed
  phrase waiting for its final pass stays as a «черновик» card (`card` with `closed`), and its `final` replaces it in
  place by `id`. A Mac that sends only `partial.he` and `final` works as before.
- The other side's gender (0.39.0): «Собеседник 👩 Женщина / 👨 Мужчина / ❔ Авто» on the call screen and on «Перевод на
  Маке», a sign and a word, the chosen one filled, framed and ticked. Every call starts as 👩 (as in 0.24.6–0.35.0);
  «Авто» lets the Mac guess from the Hebrew. It goes to the Mac at once and in every `hello` after a reconnect, the
  call's history keeps it (`other_gender`), and it is back to 👩 for the next call. A Mac without this ignores it.
- The Mac says it is alive once a second. After 3 s with no word from it, the screens show «Мак недоступен», large.
  Audio read meanwhile is thrown away, never queued, and the link tries again every 2 s.
- Every session goes through the Mac: a call (autostart or a press) and the microphone. `Core` owns the session and
  gives the link a sink:
  - the Mac's phrases become the call screen's cards, the answering machine's menu strip (`live/IvrMenu.kt`) and the
    history's lines.
- The Mac's state is always shown as a word, a sign and a colour, never a colour alone: «✓ Мак на связи · 32 мс»,
  «… Подключаюсь к Маку», «⛔ Мак занят», «✕ Мак недоступен».
- The Mac records every session (WAV and transcript) on the Mac itself. The phone records only when its user turns that on
  (`Recorder.kt`: Opus in Ogg, a call in stereo with the other side on the left, in the app's private folder).

## The phone mode (`PhoneEngine.kt`)

With «На телефоне» nothing goes to the Mac and no network is needed after one download. `MacLink` still owns the session
and reads the audio, but gives it to `PhoneEngine`, which sends the same events as the Mac:

```text
audio ─► zipformer2 int8 (ivrit.ai, sherpa-onnx) ─► AppendLive: phrases, drafts ─► Bergamot he→en→ru (Firefox) ─► the same screens
  │                               └─► pitch of the voice: the other side's gender
  └─► the same model in shorter chunks (Ahead) ─► Bergamot ─► the pale end of the open phrase
```

- Two recognizers listen (`Ahead.kt`, `live/Tail.kt`). The exact one works in chunks of 1.28 s and alone writes the cards and the
  history. The same model with chunks of 0.64 s is sooner and wrong a little more often, so its words are only shown, pale, after
  the exact ones, with their translation. It rests while the app is not in front or the phone is warm, stops for the session when it
  falls 1.5 s behind, and is not loaded on a phone with less than 6 GB.
- A phrase ends as on the Mac: at a sentence's end, or after 1 s of quiet. The last word does not wait for the next one: it is taken
  as whole once the recognizer has heard 0.5 s past it, and every heard word is translated at once.
  A menu item waits for its «press N» (`live/AppendLive.kt`, `live/MenuWords.kt`: ports of the server's `append_live.py`
  and `menu_words.py`).
- Speech that is not Hebrew shows «не иврит» and is not translated (`live/Lexicon.kt`): too few real Hebrew words for how
  unsure the recognizer was. There is no second recognizer for it. The numbers are in the code.
- In a talk nearby that is heard badly the screen says «Плохо слышно, поднеси телефон ближе» (`live/FarVoice.kt`): over the last
  8 phrases the voice hardly rises over the room and the recognizer doubts its words.
- tinyasr was tried as the Hebrew recognizer and removed: it made more errors in calls and meetings. The results are in
  [docs/tinyasr.md](docs/tinyasr.md).
- The recognizer is in the APK. The translator (69 MB) is downloaded on press from Mozilla's server (`ModelStore.kt`).
- In Accurate Gemma writes the last text of a phrase (`Finals.kt`, `GemmaMt.kt`). One phrase waits behind the one in work;
  when a third comes, the older keeps its draft, so the texts never fall behind the talk. The model is in memory only while a
  session in Accurate runs: the switch to Fast gives the waiting phrases the text they have and frees it.
- The recognizer and the translator are freed after five minutes with the app closed, no session and no call.
- There is no Whisper here. The Russian voice is the phone's own.
- A running session stays where it began; the switch takes effect at the next one.

`PhoneReplayTest` (androidTest) plays the owner's recordings through it on the phone, in a second app beside the first.
`SessionBench` (androidTest) runs whole sessions, screen and all, on a recording in place of the microphone and writes down the
delays, the processor by threads, the memory and the frames. How to run it is in its header.

## Phone calls

During a call Android silences the microphone of every ordinary app, so the app cannot hear the call by itself. The
shell user may, so the app starts a process of its own as the shell user. No other app and no computer are needed:

1. `CallGuideScreen` leads the user through it, one screen a step. The step is read off the phone (Wi-Fi, developer options,
   the pairing window), not remembered, and the names of the settings come from the phone's own Settings app.
   `PairingService` pairs the app with Wireless debugging once: the user types the six digits into its notification.
2. `ShellLink` finds the Wireless debugging port on this phone (mDNS), connects with the app's own adb client (`adb/`)
   and starts `ShellMain` from the app's APK with `app_process`, as the shell user (uid 2000).
3. `ShellMain` hands the `ICallAudio` binder of `CallAudioService` to the app through `ShellProvider`, which takes it only
   from the shell uid and only with this install's random token.
4. The service records `VOICE_DOWNLINK` (the other side, falling back to `VOICE_CALL`) and passes 16 kHz PCM to the app
   through a pipe (`CallStream`). It also presses keys in the dialer and mutes the microphone.

The pairing and the adb client come from [Shizuku-Next](https://github.com/rushiranpise/Shizuku-Next) (Apache 2.0); each
file names its source and what was changed.

Further details:

- The call service (`CallService`) sees a call by the audio mode. With autostart on, it opens the call's screen and
  starts the session.
- `CallWatch` (an `InCallService` with no UI) gives the contact's name, the call's mute, its loudspeaker and DTMF for the menu strip.
- After an app update the running process starts the new version's one; Wireless debugging is not needed.
- The process lives until the phone restarts, also with Wireless debugging off, as long as USB debugging stays on: Android
  stops `adbd` when both are off, and the process may go with it. The guide asks to leave USB debugging on. After a restart it has to be started
  again: by itself where Android lets the app switch Wireless debugging on (the first start grants
  `WRITE_SECURE_SETTINGS`), by the user on Android 17, which refuses that: a notification opens the guide, and
  `PairingService` starts the process as soon as Wireless debugging is on, with no code.
- Every connect and disconnect goes to the journal as `shell_link`.

## Install, privacy, licences

- [INSTALL.ru.md](INSTALL.ru.md): how to install the APK, the restricted-settings step and the call sound (in Russian).
- [PRIVACY.md](PRIVACY.md): what the app keeps on the phone and what goes over the network.
- [LICENSE](LICENSE): the app's own code is under the Apache License 2.0, like the Tirgum core ([tirgum-live](https://github.com/igor-markin/tirgum-live)).
- [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) and [NOTICE](NOTICE): the libraries and models with their licences, made from
  `app/src/main/assets/licenses.tsv` by `scripts/notices.py`; the About page shows the same list.

## Build

```sh
echo "sdk.dir=$ANDROID_HOME" > local.properties
scripts/fetch-deps.sh   # once: the recognizer, sherpa-onnx and Firefox's translator engine (pinned, checked)
./gradlew assembleRelease -PmacUrl=wss://<mac>.<tailnet>.ts.net:8770/ws   # JDK 17+, Android SDK 36, NDK 28.2, CMake 3.31.6
adb install -r app/build/outputs/apk/release/app-release.apk
```

`-Pvocabulary=<vocabulary.json>` builds the owner's names into the phone mode; the file is never in the repository. The
release APK is about 180 MB, most of it the two encoders of the recognizer.

The release key is not in the repository. `signingConfig` reads it from `~/.gradle/gradle.properties`:

```properties
tirgumStoreFile=/path/outside/the/repository/tirgum.jks
tirgumStorePassword=…
tirgumKeyAlias=tirgum
tirgumKeyPassword=…
```

Without these four lines the release APK is left unsigned. `-PdebugSigned` signs a trial build with the local debug key.

## Tests

- `./gradlew testDebugUnitTest` runs all unit tests, including the Compose screens under Robolectric (`ScreensTest`;
  `-Pscreens.out=<dir>` saves them as PNG). `EnglishTest` checks that no Russian word is left in the English interface.
- GitHub runs them for every pull request and for `main` (`.github/workflows/tests.yml`), and checks that the tests for the phone
  compile. The native engine and the release APK are not built there.
- `testReleaseUnitTest` cannot run `ScreensTest`, because the test activity's manifest (`ui-test-manifest`) is a
  debug-only dependency.

## Journal

Off by default: the last 400 events are only held in memory. With «Вести журнал» on (Настройки → Дополнительно), every launch writes
`files/logs/<time>.jsonl`: one JSON line per event, with `t` (ms since launch) and `ev`. The events include:

- `app_start` and `settings`;
- `session_begin` and `session_end`;
- the Mac link: `mac_start`, `mac_online`, `mac_lost`, `mac_busy`, `mac_err`, `mac_stop`;
- the call audio: `shell_link`, `call_access`, `call_watch`, `uplink`, `dtmf`;
- `system` (memory, heat, battery, CPU clocks), errors and crashes.

«Сохранить» saves the journals to `Downloads/Tirgum`, and «Отправить» opens the share sheet. In the
released app, spoken words are replaced by their length (`Trace.words`). A Mac-mode build keeps the words: do not commit
its journals.
