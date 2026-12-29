# tinyasr: tried and not used

[tinyasr](https://github.com/dkaraush/tinyasr) (commit 39021c5) was tried as the Hebrew recognizer in December 2026, in trial builds
0.60.17 to 0.60.25 only, beside the app's own zipformer2 of ivrit.ai. It was removed in 0.60.26. No public build ever had it.

**Why:** in recordings of phone menus, live speech and meetings, which is what the app is for, it made more errors than
zipformer2, it lost whole menu items, and its cards came later. Its code and models are also GPL-3.0, while the app is Apache-2.0.

## Word errors, 28.12.2026

| Recordings | zipformer2 | tinyasr |
|---|---|---|
| Phone menu, 19 whole calls | **22.7 %** | 30.1 % |
| Phone menu, 150 pieces | **30.9 %** | 37.0 % |
| Live speech, 19 pieces of one call | **12.4 %** | 19.0 % |
| Two meetings, 10 minutes each | **17.1 %** | 20.3 % |
| Read aloud (FLEURS), 792 recordings | 23.5 % | **21.0 %** |

- tinyasr lost 10 of 196 menu lines completely, zipformer2 none.
- Told to expect the words of menus (strength 3), tinyasr had 24.3 % on the 19 calls, still more than zipformer2 without any help.
  At strength 4 it had 21.2 %, but it wrote 30 menu words into a quiet meeting where nobody said them.
- A constant +20 dB on a loud meeting took tinyasr from 10.9 to 37.9 %, zipformer2 from 9.0 to 11.7 %.

## Delay on a Pixel 10 Pro XL, from the end of a phrase to its card

| | Usual | Longest |
|---|---|---|
| tinyasr as it is (0.60.17), one call | 4.7 s | 20.9 s |
| tinyasr with its phrases given sooner by the app (0.60.20), one call | 1.4 s | 2.9 s |
| zipformer2, four calls | 1.1 to 1.3 s | 2.0 s |

tinyasr gives its text for good only after a full stop, so a menu read without pauses came several items at once.

## What it was good at

- Reading aloud, as in the table above.
- Size: 36 MB for Hebrew, zipformer2 about 72 MB.
- Russian (8.7 % word errors) and English (9.1 %), 250 read recordings each.
- Telling the language from 4 s of telephone sound: Hebrew 95 of 100, Russian 100, English 99.

## Limits of this comparison

- All the menu recordings are of one menu, and the live speech is of one call.
- The reference texts of the calls and meetings were not checked by ear.
- zipformer2's FLEURS answers come from ivrit.ai's
  [public results](https://huggingface.co/datasets/ivrit-ai/hebrew-asr-bench-results); the rest was run for this comparison.
- Heating of the phone in a long talk was not measured.

## What stayed in the app

The rules for how menus say «press» (`live/MenuWords.kt`) and the gain that raises only a quiet microphone (`live/MicGain.kt`) were
made during the trial and work with zipformer2. The removed code is in the history up to `083f6f3`.
