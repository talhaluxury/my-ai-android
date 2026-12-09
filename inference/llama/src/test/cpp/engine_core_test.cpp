// Host tests for engine_core.cpp against the stub in stub/. Run with scripts/test-native.sh.
#include <chrono>
#include <cstdio>
#include <cstdlib>
#include <fstream>
#include <string>
#include <thread>
#include <vector>

#include "../../main/cpp/engine_core.h"
#include "../../main/cpp/text_utils.h"
#include "stub/llama_stub.h"

static int g_failed = 0;
#define CHECK(cond) do { if (!(cond)) { std::fprintf(stderr, "FAIL %s:%d  %s\n", __FILE__, __LINE__, #cond); g_failed++; } } while (0)
#define RUN(fn) do { g_stub.reset(); std::printf("- %s\n", #fn); fn(); } while (0)

static std::string write_tmp(const std::string &name, const std::string &bytes) {
    const std::string path = "/tmp/" + name;
    std::ofstream f(path, std::ios::binary);
    f.write(bytes.data(), static_cast<std::streamsize>(bytes.size()));
    return path;
}

static myai::Model *load_ok() {
    myai::Error e;
    myai::Model *m = myai::load_model(write_tmp("myai_ok.gguf", "GGUFxxxxxxxx"), e);
    CHECK(m != nullptr);
    return m;
}

static bool valid_utf8(const std::string &s) {
    size_t i = 0;
    while (i < s.size()) {
        unsigned char c = static_cast<unsigned char>(s[i]);
        int n = c < 0x80 ? 1 : (c >> 5) == 6 ? 2 : (c >> 4) == 14 ? 3 : (c >> 3) == 30 ? 4 : 0;
        if (n == 0 || i + n > s.size()) return false;
        for (int k = 1; k < n; k++) if ((static_cast<unsigned char>(s[i + k]) & 0xC0) != 0x80) return false;
        i += n;
    }
    return true;
}

static myai::SamplingParams params(int n_ctx = 4096, int max_new = 64) {
    myai::SamplingParams p;
    p.n_ctx = n_ctx; p.max_new = max_new; p.temperature = 0.0f;
    return p;
}

// Runs prefill + all chunks. Returns the concatenated text.
static std::string run_all(myai::Session *s, std::vector<std::string> *chunks = nullptr) {
    myai::Error e;
    CHECK(myai::prefill(s, e));
    std::string all, c;
    while (myai::next_chunk(s, c)) { all += c; if (chunks) chunks->push_back(c); }
    return all;
}

static void utf8_prefix() {
    CHECK(myai::utf8_complete_prefix("") == 0);
    CHECK(myai::utf8_complete_prefix("abc") == 3);
    CHECK(myai::utf8_complete_prefix(std::string("ab\xC3")) == 2);          // lead byte of 2-byte char only
    CHECK(myai::utf8_complete_prefix(std::string("ab\xC3\xA9")) == 4);      // complete 2-byte char
    CHECK(myai::utf8_complete_prefix(std::string("\xE2\x82")) == 0);        // 3-byte char, 2 of 3 bytes
    CHECK(myai::utf8_complete_prefix(std::string("\xF0\x9F\x98")) == 0);    // 4-byte char, 3 of 4 bytes
    CHECK(myai::utf8_complete_prefix(std::string("\x80\x80\x80\x80\x80")) == 5);  // malformed: flushed
}

static void load_errors() {
    myai::Error e;
    CHECK(myai::load_model("/tmp/definitely_missing.gguf", e) == nullptr);
    CHECK(e.code == myai::ERR_INVALID_MODEL);
    CHECK(myai::load_model(write_tmp("myai_bad.gguf", "NOPE...."), e) == nullptr);
    CHECK(e.code == myai::ERR_INVALID_MODEL);
    g_stub.fail_load = true;
    CHECK(myai::load_model(write_tmp("myai_ok.gguf", "GGUFxxxx"), e) == nullptr);
    CHECK(e.code == myai::ERR_FAILED);
    CHECK(e.message.find("unknown model architecture") != std::string::npos);  // llama's own reason is kept
}

static void load_and_meta() {
    myai::Model *m = load_ok();
    CHECK(m->n_layer == 24 && m->n_embd == 2048 && m->n_head == 16 && m->n_head_kv == 8);
    CHECK(m->n_ctx_train == 4096 && m->size_bytes == 1000000000ULL);
    myai::free_model(m);
    CHECK(g_stub.models_freed == 1);
}

static void prompt_format() {
    myai::Model *m = load_ok();
    std::string p = myai::format_prompt(m, {"system", "user"}, {"Be brief.", "Hi"});
    CHECK(p == "<|system|>Be brief.\n<|user|>Hi\n<|assistant|>");
    g_stub.has_template = false;
    p = myai::format_prompt(m, {"user"}, {"Hi"});
    CHECK(p == "<|im_start|>user\nHi<|im_end|>\n<|im_start|>assistant\n");
    myai::free_model(m);
}

static void normal_generation() {
    myai::Model *m = load_ok();
    g_stub.script = {"Hel", "lo", " wor", "ld"};
    myai::Session *s = myai::create_session(m, "hi", params());
    CHECK(run_all(s) == "Hello world");
    CHECK(s->n_gen == 4 && s->status == myai::ERR_NONE);
    myai::free_session(s);
    CHECK(g_stub.ctx_freed == 1 && g_stub.samplers_freed >= 1);
    myai::free_model(m);
}

static void utf8_split_across_tokens() {
    myai::Model *m = load_ok();
    // "é" split in 2, "€" split in 3, emoji split in 4; Urdu letter "ا" (D8 A7) split in 2.
    g_stub.script = {"a\xC3", "\xA9", "\xE2", "\x82", "\xAC", "\xF0", "\x9F", "\x98", "\x80", "\xD8", "\xA7"};
    myai::Session *s = myai::create_session(m, "hi", params());
    std::vector<std::string> chunks;
    const std::string all = run_all(s, &chunks);
    CHECK(all == "a\xC3\xA9\xE2\x82\xAC\xF0\x9F\x98\x80\xD8\xA7");
    for (const auto &c : chunks) CHECK(valid_utf8(c));  // never a half character on the Java side
    myai::free_session(s);
    myai::free_model(m);
}

static void max_tokens_skips_last_decode() {
    myai::Model *m = load_ok();
    g_stub.script = {"a", "b", "c", "d", "e", "f"};
    myai::Session *s = myai::create_session(m, "hi", params(4096, 3));
    CHECK(run_all(s) == "abc");
    CHECK(s->n_gen == 3);
    CHECK(g_stub.decode_calls == 1 + 2);  // 1 prompt chunk + feed back tokens 1 and 2 only
    myai::free_session(s);
    myai::free_model(m);
}

static void prompt_too_long() {
    myai::Model *m = load_ok();
    myai::Session *s = myai::create_session(m, std::string(300, 'x'), params(256, 16));
    myai::Error e;
    CHECK(!myai::prefill(s, e));
    CHECK(e.code == myai::ERR_PROMPT_TOO_LONG);
    CHECK(g_stub.ctx_created == 0);
    myai::free_session(s);
    myai::free_model(m);
}

static void context_clamped_to_training_length() {
    myai::Model *m = load_ok();
    g_stub.n_ctx_train = 512;
    m->n_ctx_train = 512;
    myai::Session *s = myai::create_session(m, "hi", params(8192, 100000));
    myai::Error e;
    CHECK(myai::prefill(s, e));
    CHECK(s->n_ctx == 512 && s->n_max <= 512 - s->n_prompt - 1);
    myai::free_session(s);
    myai::free_model(m);
}

static void context_alloc_failure_is_oom() {
    myai::Model *m = load_ok();
    g_stub.fail_ctx = true;
    myai::Session *s = myai::create_session(m, "hi", params());
    myai::Error e;
    CHECK(!myai::prefill(s, e));
    CHECK(e.code == myai::ERR_OUT_OF_MEMORY);
    myai::free_session(s);
    myai::free_model(m);
}

static void bad_alloc_is_caught() {
    myai::Model *m = load_ok();
    g_stub.throw_bad_alloc_in_tokenize = true;
    myai::Session *s = myai::create_session(m, "hi", params());
    myai::Error e;
    CHECK(!myai::prefill(s, e));  // must not throw out of prefill
    CHECK(e.code == myai::ERR_OUT_OF_MEMORY);
    myai::free_session(s);
    myai::free_model(m);
}

static void cancel_before_prefill() {
    myai::Model *m = load_ok();
    myai::Session *s = myai::create_session(m, "hi", params());
    myai::cancel(s);
    myai::Error e;
    CHECK(!myai::prefill(s, e));
    CHECK(e.code == myai::ERR_CANCELLED);
    CHECK(g_stub.ctx_created == 0);
    myai::free_session(s);
    myai::free_model(m);
}

static void cancel_during_prefill() {
    myai::Model *m = load_ok();
    myai::Session *s = myai::create_session(m, std::string(2000, 'x'), params(4096, 16));  // 4 chunks of 512
    g_stub.on_decode = [&](int idx) { if (idx == 1) myai::cancel(s); };
    myai::Error e;
    CHECK(!myai::prefill(s, e));
    CHECK(e.code == myai::ERR_CANCELLED);
    CHECK(g_stub.decode_calls == 2);  // stopped long before the 4th chunk
    myai::free_session(s);            // partially built session must free cleanly
    CHECK(g_stub.ctx_freed == 1);
    myai::free_model(m);
}

static void cancel_during_generation() {
    myai::Model *m = load_ok();
    g_stub.script = {"a", "b", "c", "d", "e"};
    myai::Session *s = myai::create_session(m, "hi", params());
    myai::Error e;
    CHECK(myai::prefill(s, e));
    std::string c;
    CHECK(myai::next_chunk(s, c) && c == "a");
    CHECK(myai::next_chunk(s, c) && c == "b");
    myai::cancel(s);
    CHECK(!myai::next_chunk(s, c));
    CHECK(s->status == myai::ERR_CANCELLED);
    myai::free_session(s);
    myai::free_model(m);
}

static void cancel_from_another_thread() {
    myai::Model *m = load_ok();
    for (int i = 0; i < 2000; i++) g_stub.script.push_back("x");
    g_stub.on_decode = [](int) { std::this_thread::sleep_for(std::chrono::microseconds(200)); };
    myai::Session *s = myai::create_session(m, "hi", params(4096, 4000));
    myai::Error e;
    CHECK(myai::prefill(s, e));
    std::thread t([&] { std::this_thread::sleep_for(std::chrono::milliseconds(20)); myai::cancel(s); });
    std::string c;
    int n = 0;
    while (myai::next_chunk(s, c)) n++;
    t.join();
    CHECK(n > 0 && n < 2000);
    CHECK(s->status == myai::ERR_CANCELLED);
    myai::free_session(s);
    myai::free_model(m);
}

static void decode_failure_midway() {
    myai::Model *m = load_ok();
    g_stub.script = {"a", "b", "c", "d"};
    g_stub.fail_decode_at = 3;  // call 0 = prompt, 1 and 2 feed back "a","b"; call 3 fails after "c"
    myai::Session *s = myai::create_session(m, "hi", params());
    CHECK(run_all(s) == "abc");  // text produced before the failure is still delivered
    CHECK(s->status == myai::ERR_FAILED && !s->status_message.empty());
    myai::free_session(s);
    myai::free_model(m);
}

static void bos_not_duplicated() {
    myai::Model *m = load_ok();
    myai::Session *a = myai::create_session(m, "<s>hi", params());
    myai::Session *b = myai::create_session(m, "hi", params());
    myai::Error e;
    CHECK(myai::prefill(a, e));
    CHECK(myai::prefill(b, e));
    CHECK(a->n_prompt == 5);  // '<','s','>','h','i': no extra BOS
    CHECK(b->n_prompt == 3);  // BOS + 'h','i'
    myai::free_session(a);
    myai::free_session(b);
    myai::free_model(m);
}

static void free_unprefilled_session_is_safe() {
    myai::Model *m = load_ok();
    myai::Session *s = myai::create_session(m, "hi", params());
    myai::free_session(s);
    myai::free_session(nullptr);
    myai::free_model(nullptr);
    CHECK(g_stub.ctx_freed == 0);
    myai::free_model(m);
}

int main() {
    RUN(utf8_prefix);
    RUN(load_errors);
    RUN(load_and_meta);
    RUN(prompt_format);
    RUN(normal_generation);
    RUN(utf8_split_across_tokens);
    RUN(max_tokens_skips_last_decode);
    RUN(prompt_too_long);
    RUN(context_clamped_to_training_length);
    RUN(context_alloc_failure_is_oom);
    RUN(bad_alloc_is_caught);
    RUN(cancel_before_prefill);
    RUN(cancel_during_prefill);
    RUN(cancel_during_generation);
    RUN(cancel_from_another_thread);
    RUN(decode_failure_midway);
    RUN(bos_not_duplicated);
    RUN(free_unprefilled_session_is_safe);
    if (g_failed == 0) std::printf("ALL NATIVE HOST TESTS PASSED\n");
    else std::printf("%d CHECK(S) FAILED\n", g_failed);
    return g_failed == 0 ? 0 : 1;
}
