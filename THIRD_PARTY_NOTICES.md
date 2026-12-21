# Third-party libraries

Checked on 2026-11-29 against the licence published by each project; updated for 0.55.0 on 2026-12-20, when the
phone's own recognizer and translator came back as a mode.

## Models and data

| What | Where it comes from | Licence | In the APK? | What it asks of us |
| --- | --- | --- | --- | --- |
| Hebrew streaming recognizer zipformer2-66m | [ivrit-ai/zipformer2-66m-streaming-he](https://huggingface.co/ivrit-ai/zipformer2-66m-streaming-he) | CC BY 4.0 | yes, `assets/asr` | credit ivrit.ai, link the licence, say if changed (not changed) |
| Firefox Translations models he→en 1.0 and en→ru 3.0 | [mozilla/firefox-translations-models](https://github.com/mozilla/firefox-translations-models) | MPL 2.0 (repository licence) | no, downloaded on press | keep the licence notice (not changed) |
| Gemma 4 E4B (the model of Accurate) | [litert-community/gemma-4-E4B-it-litert-lm](https://huggingface.co/litert-community/gemma-4-E4B-it-litert-lm) | Apache 2.0 | no, downloaded on press | keep the licence notice (not changed) |
| Word list `assets/lex/he.txt` | [hermitdave/FrequencyWords](https://github.com/hermitdave/FrequencyWords) | CC BY-SA 4.0 | yes | credit, link the licence; the list stays CC BY-SA 4.0 |

## Libraries

| Library | Licence |
| --- | --- |
| [OkHttp](https://github.com/square/okhttp) 4.12.0 with Okio (the WebSocket to the Mac) | Apache 2.0 |
| [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) 2.0.3 AAR (the phone mode's recognizer) | Apache 2.0 |
| [ONNX Runtime](https://github.com/microsoft/onnxruntime) 1.28.2 (inside the sherpa-onnx AAR) | MIT |
| Firefox's translator engine v0.6.0 ([mozilla/translations](https://github.com/mozilla/translations) `inference/`, pinned commit) with its Marian fork, SentencePiece, ruy, ssplit, PCRE2 | MPL 2.0 (Marian MIT, SentencePiece and ruy Apache 2.0, PCRE2 BSD) |
| Pairing and adb client copied from [Shizuku-Next](https://github.com/rushiranpise/Shizuku-Next) (commit 7e3b365, a continuation of [Shizuku](https://github.com/RikkaApps/Shizuku)), changed: `adb/Adb*.kt`, `cpp/adb_pairing.cpp` | Apache 2.0 |
| [Conscrypt](https://github.com/google/conscrypt) 2.5.3 (TLS to the phone's own adbd) | Apache 2.0 |
| [BoringSSL](https://boringssl.googlesource.com/boringssl/) 20250114, built by [vvb2060](https://github.com/vvb2060/BoringSSL_Android) (SPAKE2 of the pairing) | OpenSSL and ISC (as the package names them) |
| [LiteRT-LM](https://github.com/google-ai-edge/LiteRT-LM) 0.21.0 (runs the model of Accurate) | Apache 2.0 |
| AndroidX, Jetpack Compose, Kotlin coroutines | Apache 2.0 |

## Still to do before a public build

- An "About" screen in the app with these credits and links.
