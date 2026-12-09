#include <cstring>
#include <new>
#include <string>
#include <vector>

#include "llama_stub.h"

StubConfig g_stub;

struct llama_model { int dummy = 0; };
struct llama_vocab { int dummy = 0; };
struct llama_context { ggml_abort_callback abort_cb = nullptr; void *abort_data = nullptr; };
struct llama_sampler { std::vector<llama_sampler *> children; size_t pos = 0; bool is_chain = false; };

static llama_vocab g_vocab;
static ggml_log_callback g_log = nullptr;
static void *g_log_data = nullptr;
static std::string g_piece_storage;

void llama_backend_init(void) {}
void llama_log_set(ggml_log_callback cb, void *d) { g_log = cb; g_log_data = d; }
llama_model_params llama_model_default_params(void) { return {0, true}; }
llama_context_params llama_context_default_params(void) { return {512, 512, 512, 4, 4}; }
llama_sampler_chain_params llama_sampler_chain_default_params(void) { return {false}; }

llama_model *llama_model_load_from_file(const char *, llama_model_params) {
    if (g_stub.fail_load) {
        if (g_log) g_log(GGML_LOG_LEVEL_ERROR, "llama_model_load: error loading model: unknown model architecture: 'foo'\n", g_log_data);
        return nullptr;
    }
    return new llama_model();
}
void llama_model_free(llama_model *m) { g_stub.models_freed++; delete m; }
llama_context *llama_init_from_model(llama_model *, llama_context_params) {
    if (g_stub.fail_ctx) return nullptr;
    g_stub.ctx_created++;
    return new llama_context();
}
void llama_free(llama_context *c) { g_stub.ctx_freed++; delete c; }

const llama_vocab *llama_model_get_vocab(const llama_model *) { return &g_vocab; }
int32_t llama_model_n_ctx_train(const llama_model *) { return g_stub.n_ctx_train; }
int32_t llama_model_n_layer(const llama_model *) { return 24; }
int32_t llama_model_n_embd(const llama_model *) { return 2048; }
int32_t llama_model_n_head(const llama_model *) { return 16; }
int32_t llama_model_n_head_kv(const llama_model *) { return 8; }
uint64_t llama_model_size(const llama_model *) { return 1000000000ULL; }
uint64_t llama_model_n_params(const llama_model *) { return 1500000000ULL; }
const char *llama_model_chat_template(const llama_model *, const char *) { return g_stub.has_template ? "stub" : nullptr; }

int32_t llama_chat_apply_template(const char *tmpl, const llama_chat_message *chat, size_t n, bool add_ass, char *buf, int32_t length) {
    if (std::strcmp(tmpl, "stub") != 0) return -1;
    std::string out;
    for (size_t i = 0; i < n; i++) out += std::string("<|") + chat[i].role + "|>" + chat[i].content + "\n";
    if (add_ass) out += "<|assistant|>";
    if (static_cast<int32_t>(out.size()) <= length) std::memcpy(buf, out.data(), out.size());
    return static_cast<int32_t>(out.size());
}

llama_token llama_vocab_bos(const llama_vocab *) { return STUB_BOS; }
const char *llama_vocab_get_text(const llama_vocab *, llama_token t) { return t == STUB_BOS ? "<s>" : ""; }
bool llama_vocab_is_eog(const llama_vocab *, llama_token t) { return t == STUB_EOG; }

int32_t llama_tokenize(const llama_vocab *, const char *text, int32_t len, llama_token *tokens, int32_t max, bool add_special, bool) {
    if (g_stub.throw_bad_alloc_in_tokenize) throw std::bad_alloc();
    std::vector<llama_token> t;
    if (add_special) t.push_back(STUB_BOS);
    for (int32_t i = 0; i < len; i++) t.push_back(static_cast<unsigned char>(text[i]));
    if (static_cast<int32_t>(t.size()) > max) return -static_cast<int32_t>(t.size());
    for (size_t i = 0; i < t.size(); i++) tokens[i] = t[i];
    return static_cast<int32_t>(t.size());
}

int32_t llama_token_to_piece(const llama_vocab *, llama_token t, char *buf, int32_t length, int32_t, bool) {
    if (t < STUB_SCRIPT_BASE) return 0;
    const size_t idx = static_cast<size_t>(t - STUB_SCRIPT_BASE);
    if (idx >= g_stub.script.size()) return 0;
    g_piece_storage = g_stub.script[idx];
    if (static_cast<int32_t>(g_piece_storage.size()) > length) return -static_cast<int32_t>(g_piece_storage.size());
    std::memcpy(buf, g_piece_storage.data(), g_piece_storage.size());
    return static_cast<int32_t>(g_piece_storage.size());
}

llama_batch llama_batch_get_one(llama_token *tokens, int32_t n) { return {n, tokens}; }
int32_t llama_decode(llama_context *c, llama_batch) {
    const int idx = g_stub.decode_calls++;
    if (g_stub.on_decode) g_stub.on_decode(idx);
    if (c->abort_cb && c->abort_cb(c->abort_data)) return 2;
    if (idx == g_stub.fail_decode_at) return 1;
    return 0;
}
void llama_set_abort_callback(llama_context *c, ggml_abort_callback cb, void *d) { c->abort_cb = cb; c->abort_data = d; }

llama_sampler *llama_sampler_chain_init(llama_sampler_chain_params) { auto *s = new llama_sampler(); s->is_chain = true; return s; }
void llama_sampler_chain_add(llama_sampler *chain, llama_sampler *s) { chain->children.push_back(s); }
llama_sampler *llama_sampler_init_greedy(void) { return new llama_sampler(); }
llama_sampler *llama_sampler_init_top_k(int32_t) { return new llama_sampler(); }
llama_sampler *llama_sampler_init_top_p(float, size_t) { return new llama_sampler(); }
llama_sampler *llama_sampler_init_temp(float) { return new llama_sampler(); }
llama_sampler *llama_sampler_init_dist(uint32_t) { return new llama_sampler(); }
llama_token llama_sampler_sample(llama_sampler *s, llama_context *, int32_t) {
    const size_t i = s->pos++;
    return i < g_stub.script.size() ? STUB_SCRIPT_BASE + static_cast<llama_token>(i) : STUB_EOG;
}
void llama_sampler_free(llama_sampler *s) {
    for (auto *c : s->children) llama_sampler_free(c);
    g_stub.samplers_freed++;
    delete s;
}
