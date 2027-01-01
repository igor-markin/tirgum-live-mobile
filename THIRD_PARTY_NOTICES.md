# Third-party software and models

Made by `scripts/notices.py` from `app/src/main/assets/licenses.tsv`, which the app's About page shows too. Change that file,
then run the script. `LicensesTest` fails when a dependency of the release build has no row.

Nothing here is changed by us, except the pairing and adb client from Shizuku-Next (`adb/Adb*.kt`, `cpp/adb_pairing.cpp`) and the
translator engine (`scripts/patches`); the font is cut down by `scripts/font.py`. The word list stays under CC BY-SA 4.0.

## Models and data inside the APK

| What | Licence |
| --- | --- |
| [ivrit.ai zipformer2-66m (Hebrew recognizer)](https://huggingface.co/ivrit-ai/zipformer2-66m-streaming-he) | [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) |
| [Silero VAD (voice detector)](https://github.com/snakers4/silero-vad) | [MIT](https://github.com/snakers4/silero-vad/blob/master/LICENSE) |
| [FrequencyWords (list of Hebrew words)](https://github.com/hermitdave/FrequencyWords) | [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/) |
| [Inter (the font; cut down to the letters the app shows)](https://github.com/rsms/inter) | [OFL 1.1](https://openfontlicense.org/open-font-license-official-text/) |

## Models the app downloads when the user asks

| What | Licence |
| --- | --- |
| [Firefox Translations / Bergamot models he→en, en→ru](https://github.com/mozilla/firefox-translations-models) | [MPL 2.0](https://github.com/mozilla/firefox-translations-models/blob/main/LICENSE) |
| [Gemma 4 E4B (Google)](https://huggingface.co/litert-community/gemma-4-E4B-it-litert-lm) | [Apache 2.0](https://www.apache.org/licenses/LICENSE-2.0) |

## Libraries inside the APK

| What | Licence |
| --- | --- |
| [LiteRT-LM](https://github.com/google-ai-edge/LiteRT-LM) | [Apache 2.0](https://github.com/google-ai-edge/LiteRT-LM/blob/main/LICENSE) |
| [LiteRT](https://github.com/google-ai-edge/LiteRT) | [Apache 2.0](https://github.com/google-ai-edge/LiteRT/blob/main/LICENSE) |
| [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) | [Apache 2.0](https://github.com/k2-fsa/sherpa-onnx/blob/master/LICENSE) |
| [ONNX Runtime](https://github.com/microsoft/onnxruntime) | [MIT](https://github.com/microsoft/onnxruntime/blob/main/LICENSE) |
| [kaldi-native-fbank](https://github.com/csukuangfj/kaldi-native-fbank) | [Apache 2.0](https://github.com/csukuangfj/kaldi-native-fbank/blob/master/LICENSE) |
| [kaldi_native_io](https://github.com/csukuangfj/kaldi_native_io) | [Apache 2.0](https://github.com/csukuangfj/kaldi_native_io/blob/master/LICENSE) |
| [kaldi-hmm-gmm](https://github.com/csukuangfj/kaldi-hmm-gmm) | [Apache 2.0](https://github.com/csukuangfj/kaldi-hmm-gmm/blob/master/LICENSE) |
| [kaldi-decoder](https://github.com/k2-fsa/kaldi-decoder) | [Apache 2.0](https://github.com/k2-fsa/kaldi-decoder/blob/master/LICENSE) |
| [kaldifst with OpenFst](https://github.com/k2-fsa/kaldifst) | [Apache 2.0](https://github.com/k2-fsa/kaldifst/blob/master/LICENSE) |
| [simple-sentencepiece](https://github.com/pkufool/simple-sentencepiece) | [Apache 2.0](https://www.apache.org/licenses/LICENSE-2.0) |
| [KISS FFT](https://github.com/mborgerding/kissfft) | [BSD 3-Clause](https://github.com/mborgerding/kissfft/blob/master/COPYING) |
| [utf8proc](https://github.com/JuliaStrings/utf8proc) | [MIT](https://github.com/JuliaStrings/utf8proc/blob/master/LICENSE.md) |
| [JSON for Modern C++](https://github.com/nlohmann/json) | [MIT](https://github.com/nlohmann/json/blob/develop/LICENSE.MIT) |
| [hclust-cpp](https://github.com/csukuangfj/hclust-cpp) | [BSD 2-Clause](https://github.com/csukuangfj/hclust-cpp/blob/master/LICENSE) |
| [Eigen](https://gitlab.com/libeigen/eigen) | [MPL 2.0](https://gitlab.com/libeigen/eigen/-/blob/master/COPYING.MPL2) |
| [Bergamot translator (Mozilla)](https://github.com/mozilla/translations) | [MPL 2.0](https://github.com/mozilla/translations/blob/main/LICENSE) |
| [Marian](https://github.com/marian-nmt/marian-dev) | [MIT](https://github.com/mozilla/translations/blob/69c16b73f5e907466799d79e14b8df2241479c41/inference/marian-fork/LICENSE.md) |
| [SentencePiece](https://github.com/google/sentencepiece) | [Apache 2.0](https://github.com/google/sentencepiece/blob/master/LICENSE) |
| [esaxx](https://github.com/hillbig/esaxx) | [MIT](https://github.com/browsermt/sentencepiece/blob/ae41b7740d7006596bb9257e83340b2620db9d00/third_party/esaxx/LICENSE) |
| [Darts-clone](https://github.com/s-yata/darts-clone) | [BSD 2-Clause](https://github.com/google/sentencepiece/blob/master/third_party/darts_clone/LICENSE) |
| [Protocol Buffers (lite)](https://github.com/protocolbuffers/protobuf) | [BSD 3-Clause](https://github.com/protocolbuffers/protobuf/blob/main/LICENSE) |
| [Abseil](https://github.com/abseil/abseil-cpp) | [Apache 2.0](https://github.com/abseil/abseil-cpp/blob/master/LICENSE) |
| [ruy](https://github.com/google/ruy) | [Apache 2.0](https://github.com/google/ruy/blob/master/LICENSE) |
| [cpuinfo](https://github.com/pytorch/cpuinfo) | [BSD 2-Clause](https://github.com/pytorch/cpuinfo/blob/main/LICENSE) |
| [simd_utils](https://github.com/browsermt/simd_utils) | [BSD 2-Clause](https://github.com/browsermt/simd_utils/blob/master/LICENSE) |
| [sse2neon](https://github.com/DLTcollab/sse2neon) | [MIT](https://github.com/DLTcollab/sse2neon/blob/master/LICENSE) |
| [ssplit-cpp](https://github.com/browsermt/ssplit-cpp) | [Apache 2.0](https://github.com/browsermt/ssplit-cpp/blob/master/LICENSE.md) |
| [PCRE2](https://github.com/PCRE2Project/pcre2) | [BSD 3-Clause](https://github.com/PCRE2Project/pcre2/blob/master/LICENCE.md) |
| [yaml-cpp](https://github.com/jbeder/yaml-cpp) | [MIT](https://github.com/mozilla/translations/blob/69c16b73f5e907466799d79e14b8df2241479c41/inference/marian-fork/src/3rd_party/yaml-cpp/LICENSE) |
| [spdlog](https://github.com/gabime/spdlog) | [MIT](https://github.com/mozilla/translations/blob/69c16b73f5e907466799d79e14b8df2241479c41/inference/marian-fork/src/3rd_party/spdlog/LICENSE) |
| [{fmt} (in spdlog)](https://github.com/fmtlib/fmt) | [MIT](https://github.com/fmtlib/fmt/blob/main/LICENSE) |
| [CLI11](https://github.com/CLIUtils/CLI11) | [BSD 3-Clause](https://github.com/mozilla/translations/blob/69c16b73f5e907466799d79e14b8df2241479c41/inference/marian-fork/src/3rd_party/CLI/LICENSE) |
| [pathie-cpp](https://github.com/Quintus/pathie-cpp) | [BSD 2-Clause](https://github.com/mozilla/translations/blob/69c16b73f5e907466799d79e14b8df2241479c41/inference/marian-fork/src/3rd_party/pathie-cpp/LICENSE) |
| [zlib](https://zlib.net) | [zlib](https://github.com/mozilla/translations/blob/69c16b73f5e907466799d79e14b8df2241479c41/inference/marian-fork/src/3rd_party/zlib/zlib.h) |
| [zstr](https://github.com/mateidavid/zstr) | [MIT](https://github.com/mozilla/translations/blob/69c16b73f5e907466799d79e14b8df2241479c41/inference/marian-fork/src/3rd_party/zstr/LICENSE) |
| [mio](https://github.com/mandreyel/mio) | [MIT](https://github.com/mozilla/translations/blob/69c16b73f5e907466799d79e14b8df2241479c41/inference/marian-fork/src/3rd_party/mio/LICENSE) |
| [phf](https://github.com/wahern/phf) | [MIT](https://github.com/mozilla/translations/blob/69c16b73f5e907466799d79e14b8df2241479c41/inference/marian-fork/src/3rd_party/phf/LICENSE) |
| [cnpy](https://github.com/rogersce/cnpy) | [MIT](https://github.com/mozilla/translations/blob/69c16b73f5e907466799d79e14b8df2241479c41/inference/marian-fork/src/3rd_party/cnpy/LICENSE) |
| [ThreadPool](https://github.com/progschj/ThreadPool) | [zlib](https://github.com/mozilla/translations/blob/69c16b73f5e907466799d79e14b8df2241479c41/inference/marian-fork/src/3rd_party/threadpool.h) |
| [umHalf (HalfPrecisionFloat)](https://github.com/mozilla/translations/blob/69c16b73f5e907466799d79e14b8df2241479c41/inference/marian-fork/src/3rd_party/half_float/umHalf.h) | [BSD 3-Clause](https://github.com/mozilla/translations/blob/69c16b73f5e907466799d79e14b8df2241479c41/inference/marian-fork/src/3rd_party/half_float/umHalf.h) |
| [ExceptionWithCallStack (Microsoft)](https://github.com/microsoft/CNTK) | [MIT](https://github.com/mozilla/translations/blob/69c16b73f5e907466799d79e14b8df2241479c41/inference/marian-fork/src/3rd_party/ExceptionWithCallStack.h) |
| [any_type.h (in Marian)](https://github.com/mozilla/translations/blob/69c16b73f5e907466799d79e14b8df2241479c41/inference/marian-fork/src/3rd_party/any_type.h) | [not stated in the file](https://github.com/mozilla/translations/blob/69c16b73f5e907466799d79e14b8df2241479c41/inference/marian-fork/src/3rd_party/any_type.h) |
| [LLVM libc++ and compiler-rt (from the Android NDK)](https://libcxx.llvm.org) | [Apache 2.0 with LLVM exceptions](https://llvm.org/LICENSE.txt) |
| [Shizuku-Next, after Shizuku (pairing and adb client, changed)](https://github.com/rushiranpise/Shizuku-Next) | [Apache 2.0](https://github.com/rushiranpise/Shizuku-Next/blob/master/LICENSE) |
| [Conscrypt](https://github.com/google/conscrypt) | [Apache 2.0](https://github.com/google/conscrypt/blob/master/LICENSE) |
| [BoringSSL, built by vvb2060](https://github.com/vvb2060/BoringSSL_Android) | [OpenSSL and ISC](https://boringssl.googlesource.com/boringssl/+/refs/heads/main/LICENSE) |
| [OkHttp](https://github.com/square/okhttp) | [Apache 2.0](https://github.com/square/okhttp/blob/master/LICENSE.txt) |
| [Okio](https://github.com/square/okio) | [Apache 2.0](https://github.com/square/okio/blob/master/LICENSE.txt) |
| [AndroidX and Jetpack Compose](https://developer.android.com/jetpack/androidx) | [Apache 2.0](https://github.com/androidx/androidx/blob/androidx-main/LICENSE.txt) |
| [Kotlin](https://github.com/JetBrains/kotlin) | [Apache 2.0](https://github.com/JetBrains/kotlin/blob/master/license/LICENSE.txt) |
| [Kotlin coroutines and serialization](https://github.com/Kotlin/kotlinx.coroutines) | [Apache 2.0](https://github.com/Kotlin/kotlinx.coroutines/blob/master/LICENSE.txt) |
| [JetBrains annotations](https://github.com/JetBrains/java-annotations) | [Apache 2.0](https://github.com/JetBrains/java-annotations/blob/master/LICENSE.txt) |
| [Guava](https://github.com/google/guava) | [Apache 2.0](https://github.com/google/guava/blob/master/LICENSE) |
| [Gson](https://github.com/google/gson) | [Apache 2.0](https://github.com/google/gson/blob/main/LICENSE) |
| [Error Prone annotations](https://github.com/google/error-prone) | [Apache 2.0](https://github.com/google/error-prone/blob/master/COPYING) |
| [J2ObjC annotations](https://github.com/google/j2objc) | [Apache 2.0](https://github.com/google/j2objc/blob/master/LICENSE) |
| [JSpecify](https://github.com/jspecify/jspecify) | [Apache 2.0](https://github.com/jspecify/jspecify/blob/main/LICENSE) |
