#include <jni.h>
#include <android/log.h>
#include <cstdint>
#include <cstring>
#include <fstream>
#include <string>
#include <vector>

extern "C" {
#include "tinyasr.h"
#include "tinylid.h"
}

#define LOG_TAG "TinyASR-JNI"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO,  LOG_TAG, __VA_ARGS__)

static std::string jstrToStd(JNIEnv* env, jstring s) {
    if (!s) return {};
    const char* chars = env->GetStringUTFChars(s, nullptr);
    std::string out = chars ? chars : "";
    if (chars) env->ReleaseStringUTFChars(s, chars);
    return out;
}

static jstring stdToJstr(JNIEnv* env, const char* s) {
    return env->NewStringUTF(s ? s : "");
}

static std::vector<uint8_t> readFileBytes(const std::string& path) {
    std::ifstream f(path, std::ios::binary | std::ios::ate);
    if (!f) return {};
    std::streamsize sz = f.tellg();
    if (sz <= 0) return {};
    f.seekg(0, std::ios::beg);
    std::vector<uint8_t> buf(static_cast<size_t>(sz));
    if (!f.read(reinterpret_cast<char*>(buf.data()), sz)) return {};
    return buf;
}

static std::string g_last_error;

// ---------------- Core Library Info ----------------
extern "C" JNIEXPORT jint JNICALL
Java_com_tinyasr_studio_TinyAsrEngine_nativeVersion(JNIEnv*, jobject) {
    return static_cast<jint>(tinyasr_version());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_tinyasr_studio_TinyAsrEngine_nativeLastError(JNIEnv* env, jobject) {
    return stdToJstr(env, g_last_error.c_str());
}

// ---------------- Model Lifecycle ----------------
extern "C" JNIEXPORT jlong JNICALL
Java_com_tinyasr_studio_TinyAsrEngine_nativeLoadModel(
        JNIEnv* env, jobject, jstring asrPath, jstring vadPath, jstring paraPath, jint threads) {
    std::string asr = jstrToStd(env, asrPath);
    std::string vad = jstrToStd(env, vadPath);
    std::string para = jstrToStd(env, paraPath);

    char err[512] = {0};
    tinyasr_models* m = tinyasr_load_file(asr.c_str(), vad.c_str(), err, sizeof(err));
    if (!m) {
        g_last_error = std::string("tinyasr_load_file: ") + err;
        LOGE("%s", g_last_error.c_str());
        return 0;
    }

    if (!para.empty()) {
        char perr[256] = {0};
        if (!tinyasr_set_para_file(m, para.c_str(), perr, sizeof(perr))) {
            g_last_error = std::string("tinypar warning: ") + perr;
            LOGE("%s", g_last_error.c_str());
        }
    }

    if (threads > 0) {
        tinyasr_set_threads(m, static_cast<uint32_t>(threads));
    }
    LOGI("Loaded ASR model from %s (%d threads)", asr.c_str(), threads);
    return reinterpret_cast<jlong>(m);
}

extern "C" JNIEXPORT void JNICALL
Java_com_tinyasr_studio_TinyAsrEngine_nativeSetThreads(
        JNIEnv*, jobject, jlong handle, jint threads) {
    if (!handle) return;
    tinyasr_set_threads(reinterpret_cast<tinyasr_models*>(handle),
                        static_cast<uint32_t>(threads > 0 ? threads : 1));
}

extern "C" JNIEXPORT jint JNICALL
Java_com_tinyasr_studio_TinyAsrEngine_nativeSetPara(
        JNIEnv* env, jobject, jlong handle, jstring paraPath) {
    if (!handle) return 0;
    std::string para = jstrToStd(env, paraPath);
    char err[256] = {0};
    return tinyasr_set_para_file(
        reinterpret_cast<tinyasr_models*>(handle),
        para.empty() ? nullptr : para.c_str(),
        err, sizeof(err));
}

extern "C" JNIEXPORT void JNICALL
Java_com_tinyasr_studio_TinyAsrEngine_nativeFreeModel(JNIEnv*, jobject, jlong handle) {
    if (!handle) return;
    tinyasr_free(reinterpret_cast<tinyasr_models*>(handle));
}

// ---------------- Live Streaming Session ----------------
extern "C" JNIEXPORT jlong JNICALL
Java_com_tinyasr_studio_TinyAsrEngine_nativeSessionNew(
        JNIEnv* env, jobject, jlong modelHandle, jstring lang, jint beam, jint lowCpu) {
    if (!modelHandle) return 0;
    std::string l = jstrToStd(env, lang);
    char err[512] = {0};
    tinyasr_session* s = tinyasr_session_new(
        reinterpret_cast<const tinyasr_models*>(modelHandle),
        l.c_str(),
        nullptr,
        static_cast<uint32_t>(beam),
        lowCpu ? 1 : 0,
        err, sizeof(err));
    if (!s) {
        g_last_error = std::string("tinyasr_session_new: ") + err;
        LOGE("%s", g_last_error.c_str());
    }
    return reinterpret_cast<jlong>(s);
}

extern "C" JNIEXPORT void JNICALL
Java_com_tinyasr_studio_TinyAsrEngine_nativeSessionSetContext(
        JNIEnv* env, jobject, jlong sHandle, jstring title, jstring desc, jstring caption, jfloat score) {
    if (!sHandle) return;
    std::string t = jstrToStd(env, title);
    std::string d = jstrToStd(env, desc);
    std::string c = jstrToStd(env, caption);
    tinyasr_session_set_context(
        reinterpret_cast<tinyasr_session*>(sHandle),
        t.empty() ? nullptr : t.c_str(),
        d.empty() ? nullptr : d.c_str(),
        c.empty() ? nullptr : c.c_str(),
        score);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_tinyasr_studio_TinyAsrEngine_nativeSessionPush(
        JNIEnv* env, jobject, jlong sHandle, jfloatArray pcm) {
    if (!sHandle || !pcm) return stdToJstr(env, "[]");
    jsize n = env->GetArrayLength(pcm);
    if (n <= 0) return stdToJstr(env, "[]");
    jfloat* buf = env->GetFloatArrayElements(pcm, nullptr);
    const char* json = tinyasr_session_push(
        reinterpret_cast<tinyasr_session*>(sHandle), buf, static_cast<size_t>(n));
    env->ReleaseFloatArrayElements(pcm, buf, JNI_ABORT);
    return stdToJstr(env, json ? json : "[]");
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_tinyasr_studio_TinyAsrEngine_nativeSessionFinish(
        JNIEnv* env, jobject, jlong sHandle) {
    if (!sHandle) return stdToJstr(env, "[]");
    const char* json = tinyasr_session_finish(reinterpret_cast<tinyasr_session*>(sHandle));
    return stdToJstr(env, json ? json : "[]");
}

extern "C" JNIEXPORT void JNICALL
Java_com_tinyasr_studio_TinyAsrEngine_nativeSessionFree(JNIEnv*, jobject, jlong sHandle) {
    if (!sHandle) return;
    tinyasr_session_free(reinterpret_cast<tinyasr_session*>(sHandle));
}

// ---------------- File Transcription ----------------
extern "C" JNIEXPORT jlong JNICALL
Java_com_tinyasr_studio_TinyAsrEngine_nativeFileNew(
        JNIEnv* env, jobject, jlong modelHandle, jstring lang, jint beam) {
    if (!modelHandle) return 0;
    std::string l = jstrToStd(env, lang);
    char err[512] = {0};
    tinyasr_file* f = tinyasr_file_new(
        reinterpret_cast<const tinyasr_models*>(modelHandle),
        l.c_str(),
        static_cast<uint32_t>(beam),
        err, sizeof(err));
    if (!f) {
        g_last_error = std::string("tinyasr_file_new: ") + err;
        LOGE("%s", g_last_error.c_str());
    }
    return reinterpret_cast<jlong>(f);
}

extern "C" JNIEXPORT void JNICALL
Java_com_tinyasr_studio_TinyAsrEngine_nativeFileSetContext(
        JNIEnv* env, jobject, jlong fHandle, jstring title, jstring desc, jstring caption, jfloat score) {
    if (!fHandle) return;
    std::string t = jstrToStd(env, title);
    std::string d = jstrToStd(env, desc);
    std::string c = jstrToStd(env, caption);
    tinyasr_file_set_context(
        reinterpret_cast<tinyasr_file*>(fHandle),
        t.empty() ? nullptr : t.c_str(),
        d.empty() ? nullptr : d.c_str(),
        c.empty() ? nullptr : c.c_str(),
        score);
}

extern "C" JNIEXPORT void JNICALL
Java_com_tinyasr_studio_TinyAsrEngine_nativeFilePush(
        JNIEnv* env, jobject, jlong fHandle, jfloatArray pcm, jint offset, jint length) {
    if (!fHandle || !pcm || length <= 0) return;
    jfloat* buf = env->GetFloatArrayElements(pcm, nullptr);
    tinyasr_file_push(reinterpret_cast<tinyasr_file*>(fHandle), buf + offset, static_cast<size_t>(length));
    env->ReleaseFloatArrayElements(pcm, buf, JNI_ABORT);
}

extern "C" JNIEXPORT void JNICALL
Java_com_tinyasr_studio_TinyAsrEngine_nativeFileFinish(JNIEnv*, jobject, jlong fHandle) {
    if (!fHandle) return;
    tinyasr_file_finish(reinterpret_cast<tinyasr_file*>(fHandle));
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_tinyasr_studio_TinyAsrEngine_nativeFileNext(JNIEnv* env, jobject, jlong fHandle) {
    if (!fHandle) return nullptr;
    const char* json = tinyasr_file_next(reinterpret_cast<tinyasr_file*>(fHandle));
    return json ? env->NewStringUTF(json) : nullptr;
}

extern "C" JNIEXPORT jfloat JNICALL
Java_com_tinyasr_studio_TinyAsrEngine_nativeFileProgress(JNIEnv*, jobject, jlong fHandle) {
    if (!fHandle) return -1.0f;
    return tinyasr_file_progress(reinterpret_cast<const tinyasr_file*>(fHandle));
}

extern "C" JNIEXPORT void JNICALL
Java_com_tinyasr_studio_TinyAsrEngine_nativeFileFree(JNIEnv*, jobject, jlong fHandle) {
    if (!fHandle) return;
    tinyasr_file_free(reinterpret_cast<tinyasr_file*>(fHandle));
}

// ---------------- Spoken Language ID (tinylid: Hindi / English) ----------------
extern "C" JNIEXPORT jlong JNICALL
Java_com_tinyasr_studio_TinyAsrEngine_nativeLidLoad(
        JNIEnv* env, jobject, jstring lidPath, jstring vadPath, jint threads) {
    auto lidBytes = readFileBytes(jstrToStd(env, lidPath));
    if (lidBytes.empty()) {
        LOGE("tinylid file empty or missing");
        return 0;
    }
    TinylidModel* lid = tinylid_load(lidBytes.data(), lidBytes.size());
    if (!lid) {
        LOGE("tinylid_load failed");
        return 0;
    }
    auto vadBytes = readFileBytes(jstrToStd(env, vadPath));
    if (!vadBytes.empty()) {
        tinylid_set_vad(lid, vadBytes.data(), vadBytes.size());
    }
    if (threads > 0) {
        tinylid_set_threads(lid, static_cast<uint32_t>(threads));
    }
    return reinterpret_cast<jlong>(lid);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_tinyasr_studio_TinyAsrEngine_nativeLidDetect(
        JNIEnv* env, jobject, jlong lidHandle, jfloatArray pcm, jstring candidates) {
    if (!lidHandle || !pcm) return stdToJstr(env, "");
    jsize n = env->GetArrayLength(pcm);
    if (n <= 0) return stdToJstr(env, "");
    std::string cands = jstrToStd(env, candidates);
    char langOut[32] = {0};
    float prob = 0.0f;
    jfloat* buf = env->GetFloatArrayElements(pcm, nullptr);
    int32_t rc = tinylid_detect(
        reinterpret_cast<const TinylidModel*>(lidHandle),
        buf, static_cast<size_t>(n),
        cands.c_str(), langOut, sizeof(langOut), &prob);
    env->ReleaseFloatArrayElements(pcm, buf, JNI_ABORT);
    if (rc != 1) return stdToJstr(env, "");
    std::string res = std::string(langOut) + ":" + std::to_string(prob);
    return env->NewStringUTF(res.c_str());
}

extern "C" JNIEXPORT void JNICALL
Java_com_tinyasr_studio_TinyAsrEngine_nativeLidFree(JNIEnv*, jobject, jlong lidHandle) {
    if (!lidHandle) return;
    tinylid_free(reinterpret_cast<TinylidModel*>(lidHandle));
}
