// HOST-TEST STUB of the libmtmd subset engine_core.cpp uses (see llama.h stub for the caveat).
#pragma once
#include <cstddef>
#include <cstdint>
#include "llama.h"
struct mtmd_context; struct mtmd_bitmap; struct mtmd_input_chunk; struct mtmd_input_chunks; struct mtmd_helper_video;
enum mtmd_input_chunk_type { MTMD_INPUT_CHUNK_TYPE_TEXT, MTMD_INPUT_CHUNK_TYPE_IMAGE, MTMD_INPUT_CHUNK_TYPE_AUDIO };
struct mtmd_context_params { bool use_gpu; bool print_timings; int n_threads; bool warmup; };
struct mtmd_input_text { const char *text; size_t text_len; bool add_special; bool parse_special; };
const char *mtmd_default_marker(void);
mtmd_context_params mtmd_context_params_default(void);
mtmd_context *mtmd_init_from_file(const char *f, const llama_model *m, mtmd_context_params p);
void mtmd_free(mtmd_context *c);
bool mtmd_support_vision(const mtmd_context *c);
void mtmd_bitmap_free(mtmd_bitmap *b);
mtmd_input_chunks *mtmd_input_chunks_init(void);
size_t mtmd_input_chunks_size(const mtmd_input_chunks *c);
const mtmd_input_chunk *mtmd_input_chunks_get(const mtmd_input_chunks *c, size_t i);
void mtmd_input_chunks_free(mtmd_input_chunks *c);
mtmd_input_chunk_type mtmd_input_chunk_get_type(const mtmd_input_chunk *c);
int32_t mtmd_tokenize(const mtmd_context *c, mtmd_input_chunks *out, const mtmd_input_text *t,
                      const mtmd_bitmap *const *bitmaps, size_t n);
