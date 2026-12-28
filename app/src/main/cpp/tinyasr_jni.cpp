// The bridge to tinyasr (scripts/fetch-tinyasr.sh), only in a build with -Ptinyasr.
#include <jni.h>
#include <string.h>
#include <time.h>

#include <string>
#include <vector>

#include "tinyasr.h"
#include "tinylid.h"

namespace {
double now() {
    timespec t;
    clock_gettime(CLOCK_MONOTONIC, &t);
    return t.tv_sec + t.tv_nsec * 1e-9;
}
std::vector<uint8_t> bytes(JNIEnv *env, jbyteArray a) {
    std::vector<uint8_t> v(env->GetArrayLength(a));
    env->GetByteArrayRegion(a, 0, static_cast<jsize>(v.size()), reinterpret_cast<jbyte *>(v.data()));
    return v;
}
std::vector<float> floats(JNIEnv *env, jfloatArray a) {
    std::vector<float> v(env->GetArrayLength(a));
    env->GetFloatArrayRegion(a, 0, static_cast<jsize>(v.size()), v.data());
    return v;
}
void fail(JNIEnv *env, const char *why) { env->ThrowNew(env->FindClass("java/lang/IllegalStateException"), why); }
// UTF-8 as bytes: NewStringUTF takes Java's own variant of it
jbyteArray json(JNIEnv *env, const char *s) {
    const auto n = static_cast<jsize>(s ? strlen(s) : 0);
    jbyteArray out = env->NewByteArray(n);
    if (out && n) env->SetByteArrayRegion(out, 0, n, reinterpret_cast<const jbyte *>(s));
    return out;
}
}  // namespace

extern "C" {
JNIEXPORT jlong JNICALL Java_app_tirgumlive_NativeTinyAsr_load(JNIEnv *env, jobject, jbyteArray asr, jbyteArray vad, jint threads) {
    char err[512] = {0};
    const auto a = bytes(env, asr), v = bytes(env, vad);
    tinyasr_models *m = tinyasr_load(a.data(), a.size(), v.data(), v.size(), err, sizeof err);
    if (!m) fail(env, err);
    else tinyasr_set_threads(m, threads);
    return reinterpret_cast<jlong>(m);
}
JNIEXPORT void JNICALL Java_app_tirgumlive_NativeTinyAsr_free(JNIEnv *, jobject, jlong m) { tinyasr_free(reinterpret_cast<tinyasr_models *>(m)); }

JNIEXPORT jlong JNICALL Java_app_tirgumlive_NativeTinyAsr_open(JNIEnv *env, jobject, jlong m, jbyteArray hints, jfloat strength) {
    char err[512] = {0};
    tinyasr_session *s = tinyasr_session_new(reinterpret_cast<tinyasr_models *>(m), "he", now, 0, 0, err, sizeof err);
    if (!s) fail(env, err);
    else if (env->GetArrayLength(hints)) {
        auto h = bytes(env, hints);
        h.push_back(0);
        // as the title: only there pairs of words count too
        tinyasr_session_set_context(s, reinterpret_cast<const char *>(h.data()), nullptr, nullptr, strength);
    }
    return reinterpret_cast<jlong>(s);
}
JNIEXPORT jbyteArray JNICALL Java_app_tirgumlive_NativeTinyAsr_push(JNIEnv *env, jobject, jlong s, jfloatArray x) {
    const auto v = floats(env, x);
    return json(env, tinyasr_session_push(reinterpret_cast<tinyasr_session *>(s), v.data(), v.size()));
}
JNIEXPORT jbyteArray JNICALL Java_app_tirgumlive_NativeTinyAsr_finish(JNIEnv *env, jobject, jlong s) {
    return json(env, tinyasr_session_finish(reinterpret_cast<tinyasr_session *>(s)));
}
JNIEXPORT void JNICALL Java_app_tirgumlive_NativeTinyAsr_close(JNIEnv *, jobject, jlong s) { tinyasr_session_free(reinterpret_cast<tinyasr_session *>(s)); }

JNIEXPORT jlong JNICALL Java_app_tirgumlive_NativeTinyAsr_lidLoad(JNIEnv *env, jobject, jbyteArray lid, jbyteArray vad) {
    const auto l = bytes(env, lid), v = bytes(env, vad);
    TinylidModel *m = tinylid_load(l.data(), l.size());
    if (!m || tinylid_set_vad(m, v.data(), v.size()) != 0) {
        tinylid_free(m);
        fail(env, "tinylid");
        return 0;
    }
    return reinterpret_cast<jlong>(m);
}
JNIEXPORT void JNICALL Java_app_tirgumlive_NativeTinyAsr_lidFree(JNIEnv *, jobject, jlong m) { tinylid_free(reinterpret_cast<TinylidModel *>(m)); }
// "ru …" or "en …": what was said, heard whole
JNIEXPORT jbyteArray JNICALL Java_app_tirgumlive_NativeTinyAsr_other(JNIEnv *env, jobject, jlong m, jlong lid, jfloatArray x) {
    const auto v = floats(env, x);
    char lang[32] = {0}, err[512] = {0};
    if (tinylid_detect(reinterpret_cast<TinylidModel *>(lid), v.data(), v.size(), "ru,en", lang, sizeof lang, nullptr) != 1) return json(env, "");
    tinyasr_file *f = tinyasr_file_new(reinterpret_cast<tinyasr_models *>(m), lang, 0, err, sizeof err);
    if (!f) {
        fail(env, err);
        return nullptr;
    }
    tinyasr_file_push(f, v.data(), v.size());
    tinyasr_file_finish(f);
    std::string out;
    // each piece is a JSON array of words
    while (const char *piece = tinyasr_file_next(f)) out += out.empty() ? piece : std::string("\n") + piece;
    tinyasr_file_free(f);
    return json(env, out.empty() ? "" : (std::string(lang) + ' ' + out).c_str());
}
// how sure it is that the speech is Russian or English and not Hebrew; 0 when Hebrew is likelier or nothing is said
JNIEXPORT jfloat JNICALL Java_app_tirgumlive_NativeTinyAsr_foreign(JNIEnv *env, jobject, jlong m, jfloatArray x) {
    const auto v = floats(env, x);
    char lang[32] = {0};
    float p = 0;
    const int r = tinylid_detect(reinterpret_cast<TinylidModel *>(m), v.data(), v.size(), "he,ru,en", lang, sizeof lang, &p);
    return r == 1 && strcmp(lang, "he") != 0 ? p : 0;
}
}
