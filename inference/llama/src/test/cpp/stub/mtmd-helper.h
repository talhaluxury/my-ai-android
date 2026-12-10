#pragma once
#include "mtmd.h"
struct mtmd_helper_init_opt { int dummy; };
struct mtmd_helper_bitmap_wrapper { mtmd_bitmap *bitmap; mtmd_helper_video *video_ctx; };
mtmd_helper_init_opt mtmd_helper_init_opt_default(void);
void mtmd_helper_log_set(ggml_log_callback cb, void *user_data);
mtmd_helper_bitmap_wrapper mtmd_helper_bitmap_init_from_file(const mtmd_context *c, const char *f, bool placeholder,
                                                             mtmd_helper_init_opt opt);
void mtmd_helper_video_free(mtmd_helper_video *v);
size_t mtmd_helper_get_n_tokens(const mtmd_input_chunks *c);
llama_pos mtmd_helper_get_n_pos(const mtmd_input_chunks *c);
int32_t mtmd_helper_eval_chunk_single(mtmd_context *c, llama_context *l, const mtmd_input_chunk *chunk, llama_pos n_past,
                                      llama_seq_id seq, int32_t n_batch, bool logits_last, llama_pos *new_n_past);
