// JNI bridge between Kotlin (LlamaBridge.kt) and engine_core.cpp. It only marshals data; all inference
// logic lives in engine_core.cpp. No C++ exception may cross the JNI boundary, so every entry point
// catches everything and reports it through nativeLastError*.
#include <jni.h>

#include <mutex>
#include <new>
#include <string>
#include <vector>

#include "engine_core.h"

namespace {

std::mutex g_err_mu;
myai::Error g_err;

void set_error(const myai::Error &e) {
    std::lock_guard<std::mutex> lock(g_err_mu);
    g_err = e;
}

void set_error(int code, const char *msg) {
    myai::Error e;
    e.code = code;
    e.message = msg;
    set_error(e);
}

std::string from_bytes(JNIEnv *env, jbyteArray arr) {
    if (arr == nullptr) return {};
    const jsize n = env->GetArrayLength(arr);
    std::string s(static_cast<size_t>(n), '\0');
    if (n > 0) env->GetByteArrayRegion(arr, 0, n, reinterpret_cast<jbyte *>(&s[0]));
    return s;
}

jbyteArray to_bytes(JNIEnv *env, const std::string &s) {
    jbyteArray arr = env->NewByteArray(static_cast<jsize>(s.size()));
    if (arr == nullptr) return nullptr;  // an OutOfMemoryError is pending in the JVM
    if (!s.empty()) {
        env->SetByteArrayRegion(arr, 0, static_cast<jsize>(s.size()), reinterpret_cast<const jbyte *>(s.data()));
    }
    return arr;
}

}  // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_myai_inference_llama_LlamaBridge_nativeLoadModel(JNIEnv *env, jobject, jbyteArray jpath) {
    try {
        myai::Error e;
        myai::Model *m = myai::load_model(from_bytes(env, jpath), e);
        if (m == nullptr) {
            set_error(e);
            return 0;
        }
        set_error(myai::ERR_NONE, "");
        return reinterpret_cast<jlong>(m);
    } catch (const std::bad_alloc &) {
        set_error(myai::ERR_OUT_OF_MEMORY, "Out of memory while loading the model.");
    } catch (...) {
        set_error(myai::ERR_FAILED, "Unexpected native error while loading the model.");
    }
    return 0;
}

JNIEXPORT void JNICALL
Java_com_myai_inference_llama_LlamaBridge_nativeFreeModel(JNIEnv *, jobject, jlong ptr) {
    try {
        myai::free_model(reinterpret_cast<myai::Model *>(ptr));
    } catch (...) {
    }
}

// [nCtxTrain, nLayer, nEmbd, nHead, nHeadKv, sizeBytes, nParams] or null.
JNIEXPORT jlongArray JNICALL
Java_com_myai_inference_llama_LlamaBridge_nativeModelInfo(JNIEnv *env, jobject, jlong ptr) {
    auto *m = reinterpret_cast<myai::Model *>(ptr);
    if (m == nullptr) return nullptr;
    const jlong vals[7] = {static_cast<jlong>(m->n_ctx_train), static_cast<jlong>(m->n_layer),
                           static_cast<jlong>(m->n_embd),      static_cast<jlong>(m->n_head),
                           static_cast<jlong>(m->n_head_kv),   static_cast<jlong>(m->size_bytes),
                           static_cast<jlong>(m->n_params)};
    jlongArray arr = env->NewLongArray(7);
    if (arr == nullptr) return nullptr;
    env->SetLongArrayRegion(arr, 0, 7, vals);
    return arr;
}

// Loads a vision projector (mmproj GGUF) for an already loaded model. false = see nativeLastError*.
// The text model stays usable either way.
JNIEXPORT jboolean JNICALL
Java_com_myai_inference_llama_LlamaBridge_nativeLoadMmproj(JNIEnv *env, jobject, jlong ptr, jbyteArray jpath,
                                                           jint nThreads) {
    try {
        myai::Error e;
        const bool ok = myai::load_mmproj(reinterpret_cast<myai::Model *>(ptr), from_bytes(env, jpath), nThreads, e);
        set_error(e);
        return ok ? JNI_TRUE : JNI_FALSE;
    } catch (const std::bad_alloc &) {
        set_error(myai::ERR_OUT_OF_MEMORY, "Out of memory while loading the vision projector.");
    } catch (...) {
        set_error(myai::ERR_FAILED, "Unexpected native error while loading the vision projector.");
    }
    return JNI_FALSE;
}

// True only when a projector is loaded and it reports vision support.
JNIEXPORT jboolean JNICALL
Java_com_myai_inference_llama_LlamaBridge_nativeSupportsVision(JNIEnv *, jobject, jlong ptr) {
    auto *m = reinterpret_cast<myai::Model *>(ptr);
    return (m != nullptr && m->vision) ? JNI_TRUE : JNI_FALSE;
}

// The text that stands for one image in a prompt (empty when the build has no vision).
JNIEXPORT jbyteArray JNICALL
Java_com_myai_inference_llama_LlamaBridge_nativeMediaMarker(JNIEnv *env, jobject) {
    try {
        return to_bytes(env, myai::media_marker());
    } catch (...) {
    }
    return nullptr;
}

// Attaches image file paths (UTF-8) to a session created by nativeCreateSession, before nativePrefill.
// The prompt must contain exactly one media marker per image.
JNIEXPORT jboolean JNICALL
Java_com_myai_inference_llama_LlamaBridge_nativeSetImages(JNIEnv *env, jobject, jlong ptr, jobjectArray jpaths) {
    try {
        auto *s = reinterpret_cast<myai::Session *>(ptr);
        if (s == nullptr) return JNI_FALSE;
        std::vector<std::string> paths;
        const jsize n = jpaths == nullptr ? 0 : env->GetArrayLength(jpaths);
        for (jsize i = 0; i < n; i++) {
            auto p = static_cast<jbyteArray>(env->GetObjectArrayElement(jpaths, i));
            paths.push_back(from_bytes(env, p));
            env->DeleteLocalRef(p);
        }
        s->images = std::move(paths);
        return JNI_TRUE;
    } catch (const std::bad_alloc &) {
        set_error(myai::ERR_OUT_OF_MEMORY, "Out of memory.");
    } catch (...) {
        set_error(myai::ERR_FAILED, "Unexpected native error.");
    }
    return JNI_FALSE;
}

JNIEXPORT jint JNICALL
Java_com_myai_inference_llama_LlamaBridge_nativeLastErrorCode(JNIEnv *, jobject) {
    std::lock_guard<std::mutex> lock(g_err_mu);
    return g_err.code;
}

JNIEXPORT jbyteArray JNICALL
Java_com_myai_inference_llama_LlamaBridge_nativeLastError(JNIEnv *env, jobject) {
    std::string msg;
    {
        std::lock_guard<std::mutex> lock(g_err_mu);
        msg = g_err.message;
    }
    return to_bytes(env, msg);
}

JNIEXPORT jbyteArray JNICALL
Java_com_myai_inference_llama_LlamaBridge_nativeFormatPrompt(JNIEnv *env, jobject, jlong ptr, jobjectArray jroles,
                                                             jobjectArray jcontents) {
    try {
        const jsize n = env->GetArrayLength(jroles);
        std::vector<std::string> roles, contents;
        for (jsize i = 0; i < n; i++) {
            auto r = static_cast<jbyteArray>(env->GetObjectArrayElement(jroles, i));
            auto c = static_cast<jbyteArray>(env->GetObjectArrayElement(jcontents, i));
            roles.push_back(from_bytes(env, r));
            contents.push_back(from_bytes(env, c));
            env->DeleteLocalRef(r);
            env->DeleteLocalRef(c);
        }
        return to_bytes(env, myai::format_prompt(reinterpret_cast<myai::Model *>(ptr), roles, contents));
    } catch (const std::bad_alloc &) {
        set_error(myai::ERR_OUT_OF_MEMORY, "Out of memory while building the prompt.");
    } catch (...) {
        set_error(myai::ERR_FAILED, "Unexpected native error while building the prompt.");
    }
    return nullptr;
}

// Cheap. Returns a session handle or 0. Call nativePrefill next.
JNIEXPORT jlong JNICALL
Java_com_myai_inference_llama_LlamaBridge_nativeCreateSession(JNIEnv *env, jobject, jlong modelPtr, jbyteArray jprompt,
                                                              jint nCtx, jint nThreads, jfloat temperature, jfloat topP,
                                                              jint seed, jint maxNew) {
    try {
        myai::SamplingParams p;
        p.n_ctx = nCtx;
        p.n_threads = nThreads;
        p.temperature = temperature;
        p.top_p = topP;
        p.seed = static_cast<uint32_t>(seed);
        p.max_new = maxNew;
        myai::Session *s =
            myai::create_session(reinterpret_cast<myai::Model *>(modelPtr), from_bytes(env, jprompt), p);
        if (s == nullptr) {
            set_error(myai::ERR_FAILED, "Model is not loaded.");
            return 0;
        }
        return reinterpret_cast<jlong>(s);
    } catch (const std::bad_alloc &) {
        set_error(myai::ERR_OUT_OF_MEMORY, "Out of memory.");
    } catch (...) {
        set_error(myai::ERR_FAILED, "Unexpected native error.");
    }
    return 0;
}

// Heavy: tokenizes and processes the prompt. Interruptible with nativeCancel. false = see nativeLastError.
JNIEXPORT jboolean JNICALL
Java_com_myai_inference_llama_LlamaBridge_nativePrefill(JNIEnv *, jobject, jlong ptr) {
    try {
        myai::Error e;
        const bool ok = myai::prefill(reinterpret_cast<myai::Session *>(ptr), e);
        set_error(e);
        return ok ? JNI_TRUE : JNI_FALSE;
    } catch (...) {
        set_error(myai::ERR_FAILED, "Unexpected native error while processing the prompt.");
    }
    return JNI_FALSE;
}

// Next chunk of complete UTF-8 text, or null when generation has ended.
JNIEXPORT jbyteArray JNICALL
Java_com_myai_inference_llama_LlamaBridge_nativeNext(JNIEnv *env, jobject, jlong ptr) {
    try {
        std::string out;
        if (!myai::next_chunk(reinterpret_cast<myai::Session *>(ptr), out)) return nullptr;
        return to_bytes(env, out);
    } catch (...) {
    }
    return nullptr;
}

JNIEXPORT jintArray JNICALL
Java_com_myai_inference_llama_LlamaBridge_nativeStats(JNIEnv *env, jobject, jlong ptr) {
    auto *s = reinterpret_cast<myai::Session *>(ptr);
    const jint vals[2] = {s ? s->n_prompt : 0, s ? s->n_gen : 0};
    jintArray arr = env->NewIntArray(2);
    if (arr == nullptr) return nullptr;
    env->SetIntArrayRegion(arr, 0, 2, vals);
    return arr;
}

// Why generation ended: 0 = normal. Otherwise an error code, and nativeLastError* describe it.
JNIEXPORT jint JNICALL
Java_com_myai_inference_llama_LlamaBridge_nativeStatus(JNIEnv *, jobject, jlong ptr) {
    auto *s = reinterpret_cast<myai::Session *>(ptr);
    if (s == nullptr) return myai::ERR_NONE;
    if (s->status != myai::ERR_NONE) {
        myai::Error e;
        e.code = s->status;
        e.message = s->status_message;
        set_error(e);
    }
    return s->status;
}

JNIEXPORT void JNICALL
Java_com_myai_inference_llama_LlamaBridge_nativeCancel(JNIEnv *, jobject, jlong ptr) {
    myai::cancel(reinterpret_cast<myai::Session *>(ptr));
}

JNIEXPORT void JNICALL
Java_com_myai_inference_llama_LlamaBridge_nativeFree(JNIEnv *, jobject, jlong ptr) {
    try {
        myai::free_session(reinterpret_cast<myai::Session *>(ptr));
    } catch (...) {
    }
}

}  // extern "C"
