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

// Image understanding uses llama.cpp's libmtmd. It is compiled in only when CMake defines MYAI_VISION
// (option MYAI_ENABLE_VISION, default ON). Without it every image request fails with a clear message.
#ifdef MYAI_VISION
#include "mtmd.h"
#include "mtmd-helper.h"
#endif

namespace myai {

// Keep these numbers identical to NativeCodes in NativeErrors.kt.
enum ErrorCode : int {
    ERR_NONE = 0,
    ERR_CANCELLED = 1,
    ERR_PROMPT_TOO_LONG = 2,
    ERR_OUT_OF_MEMORY = 3,
    ERR_INVALID_MODEL = 4,
    ERR_FAILED = 5,
    ERR_NO_VISION = 6,       // images were sent but no vision projector is loaded / the build has no vision
    ERR_IMAGE_FAILED = 7,    // an image could not be read, preprocessed or encoded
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
#ifdef MYAI_VISION
    mtmd_context *mtmd = nullptr;  // vision projector (mmproj), null for text-only use
#endif
    bool vision = false;           // true only when an mmproj was loaded AND reports vision support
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
    std::vector<std::string> images;  // file paths; prompt must hold exactly one media marker per image
    SamplingParams params;
    llama_context *ctx = nullptr;
    llama_sampler *smpl = nullptr;
    std::atomic<bool> abort{false};
    int n_ctx = 0;
    int n_prompt = 0;
    int n_past = 0;  // next position to decode (position units, see decode_token_at in engine_core.cpp)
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

// Loads a vision projector (mmproj GGUF) for an already loaded text model. On failure the model stays usable
// for text, m->vision stays false and err explains why (wrong projector for this model, unsupported
// architecture, missing file, or a build without vision). Safe to call again to replace the projector.
bool load_mmproj(Model *m, const std::string &mmproj_path, int n_threads, Error &err);

// The text that stands for one image inside a prompt (libmtmd's default marker). Empty without vision.
std::string media_marker();

// Applies the model's own chat template; falls back to ChatML when the model has none or llama.cpp
// does not recognise it.
std::string format_prompt(const Model *m, const std::vector<std::string> &roles,
                          const std::vector<std::string> &contents);

// Cheap: stores the prompt and parameters. Nothing heavy happens until prefill().
// [images] are file paths of JPEG/PNG files, one per media marker in [prompt]; empty for a text-only prompt.
Session *create_session(Model *m, const std::string &prompt, const SamplingParams &p,
                        const std::vector<std::string> &images = {});

// Tokenizes, creates the llama context and processes the prompt. Can be interrupted with cancel().
bool prefill(Session *s, Error &err);

// Next chunk of complete UTF-8 text. Returns false when generation has ended; then check s->status.
bool next_chunk(Session *s, std::string &out);

void cancel(Session *s);
void free_session(Session *s);

}  // namespace myai
