#pragma once
#include <functional>
#include <string>
#include <vector>
#include "llama.h"

// Test control block for the fake llama implementation.
struct StubConfig {
    std::vector<std::string> script;  // piece returned for each sampled token; EOG after the last
    int fail_decode_at = -1;          // index of the decode call that returns 1
    bool fail_load = false;
    bool fail_ctx = false;
    bool throw_bad_alloc_in_tokenize = false;
    bool has_template = true;
    int n_ctx_train = 4096;
    std::function<void(int)> on_decode;  // called with the decode call index
    int decode_calls = 0;
    int ctx_created = 0;
    int ctx_freed = 0;
    int models_freed = 0;
    int samplers_freed = 0;
    // --- vision (libmtmd stub) ---
    bool mtmd_init_fails = false;
    bool mtmd_vision = true;
    bool unreadable_image = false;
    bool video_image = false;
    int tokenize_rc = 0;
    int eval_fail_at = -1;                 // index of the eval_chunk call that fails (-1 = never)
    int eval_calls = 0;
    int image_chunk_tokens = 10;
    int mtmd_freed = 0, bitmaps_made = 0, bitmaps_freed = 0, chunks_freed = 0;
    int batch_ext_decodes = 0;
    std::vector<int> batch_positions;      // positions given to llama_batch_ext_set_pos
    std::function<void(int)> on_eval;      // called with eval call index
    void reset() { *this = StubConfig(); }
};
extern StubConfig g_stub;
// Piece for script token index i is token id STUB_SCRIPT_BASE + i.
constexpr llama_token STUB_SCRIPT_BASE = 1000;
constexpr llama_token STUB_EOG = 999;
constexpr llama_token STUB_BOS = 256;
