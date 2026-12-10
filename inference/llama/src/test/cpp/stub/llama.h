// HOST-TEST STUB. Declares only the subset of the llama.cpp C API that engine_core.cpp uses, written from
// the API as I know it. It is NOT the real header: it proves engine_core's own logic, not that the
// signatures match the llama.cpp version you build against. That is checked by the real build / smoke test.
#pragma once
#include <cstddef>
#include <cstdint>

typedef int32_t llama_token;
typedef int32_t llama_pos;
typedef int32_t llama_seq_id;
#define LLAMA_TOKEN_NULL -1

enum ggml_log_level { GGML_LOG_LEVEL_NONE = 0, GGML_LOG_LEVEL_DEBUG = 1, GGML_LOG_LEVEL_INFO = 2,
                      GGML_LOG_LEVEL_WARN = 3, GGML_LOG_LEVEL_ERROR = 4, GGML_LOG_LEVEL_CONT = 5 };
typedef void (*ggml_log_callback)(ggml_log_level level, const char *text, void *user_data);
typedef bool (*ggml_abort_callback)(void *data);

struct llama_model;
struct llama_context;
struct llama_vocab;
struct llama_sampler;

struct llama_batch { int32_t n_tokens; llama_token *token; };
struct llama_chat_message { const char *role; const char *content; };
struct llama_model_params { int32_t n_gpu_layers; bool use_mmap; };
struct llama_context_params { uint32_t n_ctx, n_batch, n_ubatch; int32_t n_threads, n_threads_batch; };
struct llama_sampler_chain_params { bool no_perf; };

void llama_backend_init(void);
void llama_log_set(ggml_log_callback cb, void *user_data);
llama_model_params llama_model_default_params(void);
llama_context_params llama_context_default_params(void);
llama_sampler_chain_params llama_sampler_chain_default_params(void);

llama_model *llama_model_load_from_file(const char *path, llama_model_params p);
void llama_model_free(llama_model *m);
llama_context *llama_init_from_model(llama_model *m, llama_context_params p);
void llama_free(llama_context *c);

const llama_vocab *llama_model_get_vocab(const llama_model *m);
int32_t llama_model_n_ctx_train(const llama_model *m);
int32_t llama_model_n_layer(const llama_model *m);
int32_t llama_model_n_embd(const llama_model *m);
int32_t llama_model_n_head(const llama_model *m);
int32_t llama_model_n_head_kv(const llama_model *m);
uint64_t llama_model_size(const llama_model *m);
uint64_t llama_model_n_params(const llama_model *m);
const char *llama_model_chat_template(const llama_model *m, const char *name);
int32_t llama_chat_apply_template(const char *tmpl, const llama_chat_message *chat, size_t n_msg, bool add_ass,
                                  char *buf, int32_t length);

llama_token llama_vocab_bos(const llama_vocab *v);
const char *llama_vocab_get_text(const llama_vocab *v, llama_token t);
bool llama_vocab_is_eog(const llama_vocab *v, llama_token t);
int32_t llama_tokenize(const llama_vocab *v, const char *text, int32_t text_len, llama_token *tokens,
                       int32_t n_tokens_max, bool add_special, bool parse_special);
int32_t llama_token_to_piece(const llama_vocab *v, llama_token t, char *buf, int32_t length, int32_t lstrip,
                             bool special);

llama_batch llama_batch_get_one(llama_token *tokens, int32_t n_tokens);
int32_t llama_decode(llama_context *c, llama_batch b);
void llama_set_abort_callback(llama_context *c, ggml_abort_callback cb, void *data);

llama_sampler *llama_sampler_chain_init(llama_sampler_chain_params p);
void llama_sampler_chain_add(llama_sampler *chain, llama_sampler *s);
llama_sampler *llama_sampler_init_greedy(void);
llama_sampler *llama_sampler_init_top_k(int32_t k);
llama_sampler *llama_sampler_init_top_p(float p, size_t min_keep);
llama_sampler *llama_sampler_init_temp(float t);
llama_sampler *llama_sampler_init_dist(uint32_t seed);
llama_token llama_sampler_sample(llama_sampler *s, llama_context *c, int32_t idx);
void llama_sampler_free(llama_sampler *s);

// --- batch_ext subset (used only by the image path) ---
struct llama_batch_ext;
enum llama_process_type { LLAMA_PROCESS_TYPE_ENCODE, LLAMA_PROCESS_TYPE_DECODE };
llama_batch_ext *llama_batch_ext_init(llama_context *ctx);
void llama_batch_ext_free(llama_batch_ext *b);
int32_t llama_batch_ext_add_token(llama_batch_ext *b, llama_seq_id seq, llama_token tok);
int32_t llama_batch_ext_set_pos(llama_batch_ext *b, int32_t idx, llama_pos *pos);
int32_t llama_batch_ext_set_output_logits(llama_batch_ext *b, int32_t idx, bool v);
int32_t llama_process(llama_context *c, llama_process_type t, llama_batch_ext *b);
