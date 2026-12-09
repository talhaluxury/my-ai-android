// Offline inference core: a thin, JNI-free wrapper around the llama.cpp C API.
//
// jni_bridge.cpp only marshals data between Java and these functions. Keeping this layer free of JNI
// lets the logic (cancellation, UTF-8 streaming, error codes, low-memory handling) be tested on a
// normal computer, against a stub of llama.h (see src/test/cpp) or against real llama.cpp
// (src/test/cpp/smoke).
//
// Threading: every function except cancel() must be called from one thread at a time per object.
// cancel() only sets an atomic flag and may be called from any thread while the session is alive.
#pragma once

#include <atomic>
#include <cstdint>
#include <string>
#include <vector>

#include "llama.h"

namespace myai {

// Keep these numbers identical to NativeCodes in NativeErrors.kt.
enum ErrorCode : int {
    ERR_NONE = 0,
    ERR_CANCELLED = 1,
    ERR_PROMPT_TOO_LONG = 2,
    ERR_OUT_OF_MEMORY = 3,
    ERR_INVALID_MODEL = 4,
    ERR_FAILED = 5,
};

struct Error {
    int code = ERR_NONE;
    std::string message;
};

struct Model {
    llama_model *model = nullptr;
    const llama_vocab *vocab = nullptr;
    int64_t n_ctx_train = 0;
    int64_t n_layer = 0;
    int64_t n_embd = 0;
    int64_t n_head = 0;
    int64_t n_head_kv = 0;
    uint64_t size_bytes = 0;
    uint64_t n_params = 0;
};

struct SamplingParams {
    int n_ctx = 2048;
    int n_threads = 4;
    float temperature = 0.7f;
    float top_p = 0.9f;
    uint32_t seed = 0;
    int max_new = 512;
};

struct Session {
    Model *model = nullptr;
    std::string prompt;
    SamplingParams params;
    llama_context *ctx = nullptr;
    llama_sampler *smpl = nullptr;
    std::atomic<bool> abort{false};
    int n_ctx = 0;
    int n_prompt = 0;
    int n_gen = 0;
    int n_max = 0;
    bool done = false;
    int status = ERR_NONE;  // ERR_NONE after a normal end; otherwise why generation stopped early
    std::string status_message;
    std::string pending;  // raw bytes not yet emitted (may end inside a UTF-8 sequence)
};

// Returns the last ERROR line llama.cpp logged (empty if none). Used to explain load failures.
std::string last_llama_error();

// Loads a GGUF file. Returns nullptr and fills err on failure.
Model *load_model(const std::string &path, Error &err);
void free_model(Model *m);

// Applies the model's own chat template; falls back to ChatML when the model has none or llama.cpp
// does not recognise it.
std::string format_prompt(const Model *m, const std::vector<std::string> &roles,
                          const std::vector<std::string> &contents);

// Cheap: stores the prompt and parameters. Nothing heavy happens until prefill().
Session *create_session(Model *m, const std::string &prompt, const SamplingParams &p);

// Tokenizes, creates the llama context and processes the prompt. Can be interrupted with cancel().
bool prefill(Session *s, Error &err);

// Next chunk of complete UTF-8 text. Returns false when generation has ended; then check s->status.
bool next_chunk(Session *s, std::string &out);

void cancel(Session *s);
void free_session(Session *s);

}  // namespace myai
