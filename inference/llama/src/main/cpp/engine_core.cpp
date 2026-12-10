#include "engine_core.h"

#include <algorithm>
#include <cstdio>
#include <cstring>
#include <fstream>
#include <mutex>
#include <new>

#include "text_utils.h"

#ifdef __ANDROID__
#include <android/log.h>
#define MYAI_LOGW(...) __android_log_print(ANDROID_LOG_WARN, "MyAiLlama", __VA_ARGS__)
#define MYAI_LOGE(...) __android_log_print(ANDROID_LOG_ERROR, "MyAiLlama", __VA_ARGS__)
#else
#define MYAI_LOGW(...) do { std::fprintf(stderr, "[W] "); std::fprintf(stderr, __VA_ARGS__); std::fprintf(stderr, "\n"); } while (0)
#define MYAI_LOGE(...) do { std::fprintf(stderr, "[E] "); std::fprintf(stderr, __VA_ARGS__); std::fprintf(stderr, "\n"); } while (0)
#endif

namespace myai {
namespace {

std::mutex g_log_mu;
std::string g_last_llama_error;
std::once_flag g_backend_once;

// Only warnings and errors are forwarded. INFO/DEBUG output is dropped: it is noisy and we never want
// anything that could resemble user text in the system log.
void log_cb(ggml_log_level level, const char *text, void *) {
    if (text == nullptr) return;
    if (level == GGML_LOG_LEVEL_ERROR) {
        MYAI_LOGE("%s", text);
        std::string line(text);
        while (!line.empty() && (line.back() == '\n' || line.back() == '\r')) line.pop_back();
        if (!line.empty()) {
            if (line.size() > 300) line.resize(300);
            std::lock_guard<std::mutex> lock(g_log_mu);
            g_last_llama_error = line;
        }
    } else if (level == GGML_LOG_LEVEL_WARN) {
        MYAI_LOGW("%s", text);
    }
}

void clear_llama_error() {
    std::lock_guard<std::mutex> lock(g_log_mu);
    g_last_llama_error.clear();
}

void init_backend() {
    std::call_once(g_backend_once, [] {
        llama_log_set(log_cb, nullptr);
#ifdef MYAI_VISION
        mtmd_helper_log_set(log_cb, nullptr);  // also sets the libmtmd logger
#endif
        llama_backend_init();
    });
}

bool abort_cb(void *data) { return static_cast<Session *>(data)->abort.load(std::memory_order_relaxed); }

std::string chatml_fallback(const std::vector<std::string> &roles, const std::vector<std::string> &contents) {
    std::string out;
    for (size_t i = 0; i < roles.size(); i++) {
        out += "<|im_start|>" + roles[i] + "\n" + contents[i] + "<|im_end|>\n";
    }
    out += "<|im_start|>assistant\n";
    return out;
}

void fail(Error &err, int code, const std::string &msg) {
    err.code = code;
    err.message = msg;
}

[[maybe_unused]] bool has_gguf_magic(const std::string &path) {
    std::ifstream f(path, std::ios::binary);
    char magic[4] = {0, 0, 0, 0};
    return f && f.read(magic, 4) && std::memcmp(magic, "GGUF", 4) == 0;
}

#ifdef MYAI_VISION
// RAII owners so every early return frees libmtmd objects.
struct BitmapList {
    std::vector<mtmd_bitmap *> v;
    BitmapList() = default;
    BitmapList(const BitmapList &) = delete;
    BitmapList &operator=(const BitmapList &) = delete;
    ~BitmapList() {
        for (mtmd_bitmap *b : v) mtmd_bitmap_free(b);
    }
};
struct ChunkList {
    mtmd_input_chunks *p = nullptr;
    ChunkList() : p(mtmd_input_chunks_init()) {}
    ChunkList(const ChunkList &) = delete;
    ChunkList &operator=(const ChunkList &) = delete;
    ~ChunkList() {
        if (p != nullptr) mtmd_input_chunks_free(p);
    }
};

// One token of generation after a multimodal prompt. The position is tracked explicitly (the helper reports
// n_past in position units, which differ from the KV cell count for M-RoPE vision models) and the batch is
// built exactly like libmtmd's own text decoding does.
int decode_token_at(llama_context *ctx, llama_token tok, llama_pos pos) {
    llama_batch_ext *b = llama_batch_ext_init(ctx);
    if (b == nullptr) return -1;
    const int32_t idx = llama_batch_ext_add_token(b, 0, tok);
    int rc = -1;
    if (idx >= 0) {
        llama_pos p = pos;
        llama_batch_ext_set_pos(b, idx, &p);
        llama_batch_ext_set_output_logits(b, idx, true);
        rc = llama_process(ctx, LLAMA_PROCESS_TYPE_DECODE, b);
    }
    llama_batch_ext_free(b);
    return rc;
}
#endif

}  // namespace

std::string last_llama_error() {
    std::lock_guard<std::mutex> lock(g_log_mu);
    return g_last_llama_error;
}

Model *load_model(const std::string &path, Error &err) {
    err = Error{};
    init_backend();
    {
        std::ifstream f(path, std::ios::binary);
        char magic[4] = {0, 0, 0, 0};
        if (!f || !f.read(magic, 4)) {
            fail(err, ERR_INVALID_MODEL, "The model file cannot be read. Import it again in Models.");
            return nullptr;
        }
        if (std::memcmp(magic, "GGUF", 4) != 0) {
            fail(err, ERR_INVALID_MODEL, "This file is not a GGUF model.");
            return nullptr;
        }
    }
    clear_llama_error();
    try {
        llama_model_params mp = llama_model_default_params();
        mp.n_gpu_layers = 0;  // CPU only
        llama_model *m = llama_model_load_from_file(path.c_str(), mp);
        if (m == nullptr) {
            std::string why = last_llama_error();
            fail(err, ERR_FAILED,
                 why.empty() ? "llama.cpp could not load this model. The file may be corrupt, use an "
                               "architecture this app version does not support, or not fit in memory."
                             : why);
            return nullptr;
        }
        auto *h = new Model();
        h->model = m;
        h->vocab = llama_model_get_vocab(m);
        h->n_ctx_train = llama_model_n_ctx_train(m);
        h->n_layer = llama_model_n_layer(m);
        h->n_embd = llama_model_n_embd(m);
        h->n_head = llama_model_n_head(m);
        h->n_head_kv = llama_model_n_head_kv(m);
        h->size_bytes = llama_model_size(m);
        h->n_params = llama_model_n_params(m);
        return h;
    } catch (const std::bad_alloc &) {
        fail(err, ERR_OUT_OF_MEMORY, "Out of memory while loading the model.");
    } catch (...) {
        fail(err, ERR_FAILED, "Unexpected native error while loading the model.");
    }
    return nullptr;
}

void free_model(Model *m) {
    if (m == nullptr) return;
#ifdef MYAI_VISION
    if (m->mtmd != nullptr) mtmd_free(m->mtmd);  // must go before the text model it refers to
    m->mtmd = nullptr;
#endif
    if (m->model != nullptr) llama_model_free(m->model);
    delete m;
}

bool load_mmproj(Model *m, const std::string &mmproj_path, int n_threads, Error &err) {
    err = Error{};
    if (m == nullptr || m->model == nullptr) {
        fail(err, ERR_FAILED, "The model is not loaded.");
        return false;
    }
#ifdef MYAI_VISION
    init_backend();
    if (!has_gguf_magic(mmproj_path)) {
        fail(err, ERR_INVALID_MODEL,
             "The vision projector (mmproj) file is missing or is not a GGUF file. Import it again in Models.");
        return false;
    }
    if (m->mtmd != nullptr) {
        mtmd_free(m->mtmd);
        m->mtmd = nullptr;
    }
    m->vision = false;
    clear_llama_error();
    try {
        mtmd_context_params cp = mtmd_context_params_default();
        cp.use_gpu = false;       // CPU only, like the text model
        cp.print_timings = false;
        cp.warmup = false;        // skip the warm-up encode: saves time and a large temporary buffer
        cp.n_threads = std::max(1, n_threads);
        mtmd_context *ctx = mtmd_init_from_file(mmproj_path.c_str(), m->model, cp);
        if (ctx == nullptr) {
            const std::string why = last_llama_error();
            fail(err, ERR_FAILED,
                 why.empty() ? "The vision projector could not be loaded. It may belong to a different model, use an "
                               "architecture this app version does not support, or not fit in memory."
                             : why);
            return false;
        }
        if (!mtmd_support_vision(ctx)) {
            mtmd_free(ctx);
            fail(err, ERR_NO_VISION, "This projector file does not provide image understanding (it may be audio-only).");
            return false;
        }
        m->mtmd = ctx;
        m->vision = true;
        return true;
    } catch (const std::bad_alloc &) {
        fail(err, ERR_OUT_OF_MEMORY, "Out of memory while loading the vision projector.");
    } catch (const std::exception &e) {
        fail(err, ERR_FAILED, std::string("The vision projector failed to load: ") + e.what());
    } catch (...) {
        fail(err, ERR_FAILED, "Unexpected native error while loading the vision projector.");
    }
    return false;
#else
    (void)mmproj_path;
    (void)n_threads;
    fail(err, ERR_NO_VISION, "This build of the app does not include image support.");
    return false;
#endif
}

std::string media_marker() {
#ifdef MYAI_VISION
    const char *mk = mtmd_default_marker();
    return mk != nullptr ? std::string(mk) : std::string();
#else
    return std::string();
#endif
}

std::string format_prompt(const Model *m, const std::vector<std::string> &roles,
                          const std::vector<std::string> &contents) {
    const size_t n = std::min(roles.size(), contents.size());
    try {
        const char *tmpl = (m != nullptr) ? llama_model_chat_template(m->model, nullptr) : nullptr;
        if (tmpl != nullptr && n > 0) {
            std::vector<llama_chat_message> msgs(n);
            for (size_t i = 0; i < n; i++) {
                msgs[i].role = roles[i].c_str();
                msgs[i].content = contents[i].c_str();
            }
            std::vector<char> buf(8192);
            int32_t len = llama_chat_apply_template(tmpl, msgs.data(), n, true, buf.data(),
                                                    static_cast<int32_t>(buf.size()));
            if (len > static_cast<int32_t>(buf.size())) {
                buf.resize(static_cast<size_t>(len));
                len = llama_chat_apply_template(tmpl, msgs.data(), n, true, buf.data(),
                                                static_cast<int32_t>(buf.size()));
            }
            if (len > 0) return std::string(buf.data(), static_cast<size_t>(len));
        }
    } catch (...) {
        // fall through to ChatML
    }
    return chatml_fallback(roles, contents);
}

Session *create_session(Model *m, const std::string &prompt, const SamplingParams &p,
                        const std::vector<std::string> &images) {
    if (m == nullptr) return nullptr;
    auto *s = new (std::nothrow) Session();
    if (s == nullptr) return nullptr;
    s->model = m;
    s->prompt = prompt;
    s->params = p;
    s->images = images;
    return s;
}

namespace {

// Avoid a double BOS when the chat template already starts with the BOS text.
bool wants_special_tokens(const llama_vocab *vocab, const std::string &prompt) {
    const llama_token bos = llama_vocab_bos(vocab);
    if (bos != LLAMA_TOKEN_NULL) {
        const char *bos_text = llama_vocab_get_text(vocab, bos);
        if (bos_text != nullptr && bos_text[0] != '\0' && prompt.rfind(bos_text, 0) == 0) return false;
    }
    return true;
}

// Validates the prompt size against the context, then creates the llama context. On success s->ctx is set and
// n_batch_out holds the logical batch size. [need] is the number of positions the prompt will occupy.
bool setup_context(Session *s, int need, int n_batch_wanted, int &n_batch_out, Error &err) {
    int n_ctx = s->params.n_ctx;
    if (s->model->n_ctx_train > 0 && n_ctx > s->model->n_ctx_train) n_ctx = static_cast<int>(s->model->n_ctx_train);
    if (n_ctx < 64) {
        fail(err, ERR_FAILED, "The context size is too small.");
        return false;
    }
    if (need >= n_ctx - 8) {
        fail(err, ERR_PROMPT_TOO_LONG, std::to_string(need) + " tokens, context " + std::to_string(n_ctx));
        return false;
    }
    s->n_ctx = n_ctx;
    s->n_prompt = need;
    s->n_max = std::max(1, std::min(s->params.max_new, n_ctx - need - 1));

    llama_context_params cp = llama_context_default_params();
    cp.n_ctx = static_cast<uint32_t>(n_ctx);
    cp.n_batch = static_cast<uint32_t>(std::min(n_batch_wanted, n_ctx));
    cp.n_ubatch = cp.n_batch;
    cp.n_threads = std::max(1, s->params.n_threads);
    cp.n_threads_batch = cp.n_threads;
    clear_llama_error();
    s->ctx = llama_init_from_model(s->model->model, cp);
    if (s->ctx == nullptr) {
        fail(err, ERR_OUT_OF_MEMORY,
             "Could not create the inference context (context size " + std::to_string(n_ctx) +
                 "). Lower the context size in Settings or close other apps.");
        return false;
    }
    llama_set_abort_callback(s->ctx, abort_cb, s);
    n_batch_out = static_cast<int>(cp.n_batch);
    return true;
}

void setup_sampler(Session *s) {
    llama_sampler *chain = llama_sampler_chain_init(llama_sampler_chain_default_params());
    if (s->params.temperature <= 0.0f) {
        llama_sampler_chain_add(chain, llama_sampler_init_greedy());
    } else {
        llama_sampler_chain_add(chain, llama_sampler_init_top_k(40));
        llama_sampler_chain_add(chain, llama_sampler_init_top_p(s->params.top_p, 1));
        llama_sampler_chain_add(chain, llama_sampler_init_temp(s->params.temperature));
        llama_sampler_chain_add(chain, llama_sampler_init_dist(s->params.seed));
    }
    s->smpl = chain;
}

size_t count_occurrences(const std::string &text, const std::string &needle) {
    if (needle.empty()) return 0;
    size_t n = 0;
    for (size_t pos = text.find(needle); pos != std::string::npos; pos = text.find(needle, pos + needle.size())) n++;
    return n;
}

#ifdef MYAI_VISION
// Image prompt: tokenise text + images with libmtmd, encode the images, decode everything chunk by chunk
// (checking the cancel flag between chunks). Returns false and fills err on any failure.
bool prefill_with_images(Session *s, Error &err) {
    Model *m = s->model;
    if (!m->vision || m->mtmd == nullptr) {
        fail(err, ERR_NO_VISION,
             "This model has no vision projector loaded, so it cannot look at images. Import a vision model "
             "together with its mmproj file in Models.");
        return false;
    }
    const std::string marker = media_marker();
    if (marker.empty() || count_occurrences(s->prompt, marker) != s->images.size()) {
        fail(err, ERR_FAILED, "Internal error: the number of image markers does not match the number of images.");
        return false;
    }

    BitmapList bitmaps;
    for (const std::string &path : s->images) {
        if (s->abort.load()) {
            fail(err, ERR_CANCELLED, "CANCELLED");
            return false;
        }
        mtmd_helper_bitmap_wrapper w =
            mtmd_helper_bitmap_init_from_file(m->mtmd, path.c_str(), false, mtmd_helper_init_opt_default());
        if (w.video_ctx != nullptr) {
            mtmd_helper_video_free(w.video_ctx);
            if (w.bitmap != nullptr) mtmd_bitmap_free(w.bitmap);
            fail(err, ERR_IMAGE_FAILED, "Only still images are supported.");
            return false;
        }
        if (w.bitmap == nullptr) {
            fail(err, ERR_IMAGE_FAILED, "An attached image could not be read. Attach it again.");
            return false;
        }
        bitmaps.v.push_back(w.bitmap);
    }

    ChunkList chunks;
    if (chunks.p == nullptr) {
        fail(err, ERR_OUT_OF_MEMORY, "Out of memory while preparing the image.");
        return false;
    }
    mtmd_input_text txt;
    txt.text = s->prompt.c_str();
    txt.text_len = s->prompt.size();
    txt.add_special = wants_special_tokens(m->vocab, s->prompt);
    txt.parse_special = true;
    std::vector<const mtmd_bitmap *> ptrs(bitmaps.v.begin(), bitmaps.v.end());
    clear_llama_error();
    const int32_t trc = mtmd_tokenize(m->mtmd, chunks.p, &txt, ptrs.data(), ptrs.size());
    if (trc != 0) {
        if (trc == 1) {
            fail(err, ERR_FAILED, "Internal error: the number of image markers does not match the number of images.");
        } else {
            fail(err, ERR_IMAGE_FAILED, "An attached image could not be prepared for this model.");
        }
        return false;
    }
    const size_t n_tok = mtmd_helper_get_n_tokens(chunks.p);
    const llama_pos n_pos = mtmd_helper_get_n_pos(chunks.p);
    const int need = static_cast<int>(std::max<size_t>(n_tok, static_cast<size_t>(std::max<llama_pos>(n_pos, 0))));

    int n_batch = 0;
    if (!setup_context(s, need, 1024, n_batch, err)) return false;

    llama_pos n_past = 0;
    const size_t n_chunks = mtmd_input_chunks_size(chunks.p);
    for (size_t i = 0; i < n_chunks; i++) {
        if (s->abort.load()) {
            fail(err, ERR_CANCELLED, "CANCELLED");
            return false;
        }
        const mtmd_input_chunk *chunk = mtmd_input_chunks_get(chunks.p, i);
        const bool is_image = mtmd_input_chunk_get_type(chunk) == MTMD_INPUT_CHUNK_TYPE_IMAGE;
        llama_pos new_past = n_past;
        const int32_t rc = mtmd_helper_eval_chunk_single(m->mtmd, s->ctx, chunk, n_past, 0, n_batch,
                                                         /*logits_last=*/i + 1 == n_chunks, &new_past);
        if (rc != 0) {
            if (s->abort.load()) {
                fail(err, ERR_CANCELLED, "CANCELLED");
            } else if (is_image) {
                const std::string why = last_llama_error();
                fail(err, ERR_IMAGE_FAILED,
                     "The model could not process the image (code " + std::to_string(rc) + ")." +
                         (why.empty() ? std::string() : " " + why));
            } else {
                fail(err, ERR_FAILED, "Decoding the prompt failed (code " + std::to_string(rc) + ").");
            }
            return false;
        }
        n_past = new_past;
    }
    s->n_past = n_past;
    s->n_prompt = static_cast<int>(n_tok);
    setup_sampler(s);
    return true;
}
#endif

}  // namespace

bool prefill(Session *s, Error &err) {
    err = Error{};
    if (s == nullptr || s->model == nullptr) {
        fail(err, ERR_FAILED, "Model is not loaded.");
        return false;
    }
    try {
        if (s->abort.load()) {
            fail(err, ERR_CANCELLED, "CANCELLED");
            return false;
        }
        if (!s->images.empty()) {
#ifdef MYAI_VISION
            return prefill_with_images(s, err);
#else
            fail(err, ERR_NO_VISION, "This build of the app does not include image support.");
            return false;
#endif
        }
        const llama_vocab *vocab = s->model->vocab;
        const std::string &prompt = s->prompt;
        const bool add_special = wants_special_tokens(vocab, prompt);

        const int32_t need = -llama_tokenize(vocab, prompt.c_str(), static_cast<int32_t>(prompt.size()), nullptr, 0,
                                             add_special, true);
        if (need <= 0) {
            fail(err, ERR_FAILED, "Tokenization failed.");
            return false;
        }
        std::vector<llama_token> tokens(static_cast<size_t>(need));
        if (llama_tokenize(vocab, prompt.c_str(), static_cast<int32_t>(prompt.size()), tokens.data(),
                           static_cast<int32_t>(tokens.size()), add_special, true) < 0) {
            fail(err, ERR_FAILED, "Tokenization failed.");
            return false;
        }

        int n_batch = 0;
        if (!setup_context(s, need, 512, n_batch, err)) return false;

        // Process the prompt in chunks so a cancel request is noticed between chunks (and, through the
        // abort callback, inside a chunk).
        for (int i = 0; i < need; i += n_batch) {
            if (s->abort.load()) {
                fail(err, ERR_CANCELLED, "CANCELLED");
                return false;
            }
            const int n = std::min(n_batch, need - i);
            llama_batch batch = llama_batch_get_one(tokens.data() + i, n);
            const int rc = llama_decode(s->ctx, batch);
            if (rc != 0) {
                if (rc == 2 || s->abort.load()) {
                    fail(err, ERR_CANCELLED, "CANCELLED");
                } else {
                    fail(err, ERR_FAILED, "Decoding the prompt failed (code " + std::to_string(rc) + ").");
                }
                return false;
            }
        }
        s->n_past = need;
        setup_sampler(s);
        return true;
    } catch (const std::bad_alloc &) {
        fail(err, ERR_OUT_OF_MEMORY, "Out of memory while processing the prompt.");
    } catch (...) {
        fail(err, ERR_FAILED, "Unexpected native error while processing the prompt.");
    }
    return false;
}

bool next_chunk(Session *s, std::string &out) {
    out.clear();
    if (s == nullptr || s->ctx == nullptr || s->smpl == nullptr) return false;
    try {
        for (;;) {
            if (s->done) {
                if (!s->pending.empty()) {
                    out.swap(s->pending);
                    s->pending.clear();
                    return true;
                }
                return false;
            }
            if (s->abort.load()) {
                s->status = ERR_CANCELLED;
                s->pending.clear();
                s->done = true;
                continue;
            }
            if (s->n_gen >= s->n_max) {
                s->done = true;
                continue;
            }
            llama_token tok = llama_sampler_sample(s->smpl, s->ctx, -1);
            if (llama_vocab_is_eog(s->model->vocab, tok)) {
                s->done = true;
                continue;
            }
            char buf[256];
            int n = llama_token_to_piece(s->model->vocab, tok, buf, sizeof(buf), 0, false);
            if (n < 0) {
                std::vector<char> big(static_cast<size_t>(-n));
                n = llama_token_to_piece(s->model->vocab, tok, big.data(), static_cast<int32_t>(big.size()), 0, false);
                if (n > 0) s->pending.append(big.data(), static_cast<size_t>(n));
            } else if (n > 0) {
                s->pending.append(buf, static_cast<size_t>(n));
            }
            s->n_gen++;

            // The last token does not need to be fed back; skipping it saves one decode.
            if (s->n_gen < s->n_max) {
                int rc;
#ifdef MYAI_VISION
                if (!s->images.empty()) {
                    rc = decode_token_at(s->ctx, tok, s->n_past);
                } else
#endif
                {
                    llama_batch batch = llama_batch_get_one(&tok, 1);
                    rc = llama_decode(s->ctx, batch);
                }
                s->n_past++;
                if (rc != 0) {
                    if (rc == 2 || s->abort.load()) {
                        s->status = ERR_CANCELLED;
                    } else {
                        s->status = ERR_FAILED;
                        s->status_message = "Generation failed (decode code " + std::to_string(rc) + ").";
                    }
                    s->done = true;
                }
            }

            const size_t k = utf8_complete_prefix(s->pending);
            if (k > 0) {
                out.assign(s->pending, 0, k);
                s->pending.erase(0, k);
                return true;
            }
        }
    } catch (const std::bad_alloc &) {
        s->status = ERR_OUT_OF_MEMORY;
        s->status_message = "Out of memory while generating.";
    } catch (...) {
        s->status = ERR_FAILED;
        s->status_message = "Unexpected native error while generating.";
    }
    s->done = true;
    s->pending.clear();
    return false;
}

void cancel(Session *s) {
    if (s != nullptr) s->abort.store(true);
}

void free_session(Session *s) {
    if (s == nullptr) return;
    if (s->smpl != nullptr) llama_sampler_free(s->smpl);
    if (s->ctx != nullptr) llama_free(s->ctx);
    delete s;
}

}  // namespace myai
