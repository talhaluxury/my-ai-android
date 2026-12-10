#include <cstring>
#include <string>
#include <vector>
#include "llama_stub.h"
#include "mtmd-helper.h"

struct mtmd_context { int dummy = 0; };
struct mtmd_bitmap { int dummy = 0; };
struct mtmd_input_chunk { mtmd_input_chunk_type type; };
struct mtmd_input_chunks { std::vector<mtmd_input_chunk> v; };
struct mtmd_helper_video { int dummy = 0; };
struct llama_batch_ext { llama_context *ctx = nullptr; std::vector<llama_token> toks; };

static const char *kMarker = "<__media__>";
const char *mtmd_default_marker(void) { return kMarker; }
mtmd_context_params mtmd_context_params_default(void) { return {true, true, 4, true}; }
mtmd_context *mtmd_init_from_file(const char *, const llama_model *, mtmd_context_params p) {
    if (g_stub.mtmd_init_fails) return nullptr;
    (void)p;
    return new mtmd_context();
}
void mtmd_free(mtmd_context *c) { g_stub.mtmd_freed++; delete c; }
bool mtmd_support_vision(const mtmd_context *) { return g_stub.mtmd_vision; }
void mtmd_bitmap_free(mtmd_bitmap *b) { g_stub.bitmaps_freed++; delete b; }
mtmd_input_chunks *mtmd_input_chunks_init(void) { return new mtmd_input_chunks(); }
size_t mtmd_input_chunks_size(const mtmd_input_chunks *c) { return c->v.size(); }
const mtmd_input_chunk *mtmd_input_chunks_get(const mtmd_input_chunks *c, size_t i) { return &c->v[i]; }
void mtmd_input_chunks_free(mtmd_input_chunks *c) { g_stub.chunks_freed++; delete c; }
mtmd_input_chunk_type mtmd_input_chunk_get_type(const mtmd_input_chunk *c) { return c->type; }

// Mirrors libmtmd: one image per marker, text between markers becomes text chunks. rc 1 = count mismatch.
int32_t mtmd_tokenize(const mtmd_context *, mtmd_input_chunks *out, const mtmd_input_text *t,
                      const mtmd_bitmap *const *, size_t n) {
    if (g_stub.tokenize_rc != 0) return g_stub.tokenize_rc;
    std::string text(t->text, t->text_len);
    size_t markers = 0;
    for (size_t p = text.find(kMarker); p != std::string::npos; p = text.find(kMarker, p + 1)) markers++;
    if (markers != n) return 1;
    size_t pos = 0;
    for (size_t p = text.find(kMarker); p != std::string::npos; p = text.find(kMarker, pos)) {
        if (p > pos) out->v.push_back({MTMD_INPUT_CHUNK_TYPE_TEXT});
        out->v.push_back({MTMD_INPUT_CHUNK_TYPE_IMAGE});
        pos = p + std::strlen(kMarker);
    }
    if (pos < text.size()) out->v.push_back({MTMD_INPUT_CHUNK_TYPE_TEXT});
    return 0;
}

mtmd_helper_init_opt mtmd_helper_init_opt_default(void) { return {0}; }
void mtmd_helper_log_set(ggml_log_callback, void *) {}
mtmd_helper_bitmap_wrapper mtmd_helper_bitmap_init_from_file(const mtmd_context *, const char *, bool, mtmd_helper_init_opt) {
    if (g_stub.video_image) return {new mtmd_bitmap(), new mtmd_helper_video()};
    if (g_stub.unreadable_image) return {nullptr, nullptr};
    g_stub.bitmaps_made++;
    return {new mtmd_bitmap(), nullptr};
}
void mtmd_helper_video_free(mtmd_helper_video *v) { delete v; }
size_t mtmd_helper_get_n_tokens(const mtmd_input_chunks *c) {
    size_t n = 0;
    for (auto &k : c->v) n += k.type == MTMD_INPUT_CHUNK_TYPE_IMAGE ? g_stub.image_chunk_tokens : 5;
    return n;
}
llama_pos mtmd_helper_get_n_pos(const mtmd_input_chunks *c) { return static_cast<llama_pos>(mtmd_helper_get_n_tokens(c)); }
int32_t mtmd_helper_eval_chunk_single(mtmd_context *, llama_context *, const mtmd_input_chunk *chunk, llama_pos n_past,
                                      llama_seq_id, int32_t, bool, llama_pos *new_n_past) {
    const int idx = g_stub.eval_calls++;
    if (g_stub.on_eval) g_stub.on_eval(idx);
    if (idx == g_stub.eval_fail_at) return 1;
    *new_n_past = n_past + (chunk->type == MTMD_INPUT_CHUNK_TYPE_IMAGE ? g_stub.image_chunk_tokens : 5);
    return 0;
}

llama_batch_ext *llama_batch_ext_init(llama_context *ctx) { auto *b = new llama_batch_ext(); b->ctx = ctx; return b; }
void llama_batch_ext_free(llama_batch_ext *b) { delete b; }
int32_t llama_batch_ext_add_token(llama_batch_ext *b, llama_seq_id, llama_token t) { b->toks.push_back(t); return static_cast<int32_t>(b->toks.size()) - 1; }
int32_t llama_batch_ext_set_pos(llama_batch_ext *, int32_t, llama_pos *p) { g_stub.batch_positions.push_back(*p); return 0; }
int32_t llama_batch_ext_set_output_logits(llama_batch_ext *, int32_t, bool) { return 0; }
int32_t llama_process(llama_context *c, llama_process_type, llama_batch_ext *) {
    g_stub.batch_ext_decodes++;
    // Reuse the text decode hook so cancel/failure scripts behave the same.
    return llama_decode(c, llama_batch_get_one(nullptr, 1));
}
