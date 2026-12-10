// Host tests for the image path of engine_core.cpp (compiled with -DMYAI_VISION) against stubs of llama.h and
// libmtmd. Run with scripts/test-native.sh. Proves MY logic (error codes, cleanup, positions, cancel); it does
// not prove that real llama.cpp/libmtmd accept the calls: the real-header compile and the smoke test do that.
#include <cstdio>
#include <fstream>
#include <string>
#include <vector>

#include "../../main/cpp/engine_core.h"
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

static myai::SamplingParams params(int n_ctx = 4096, int max_new = 64) {
    myai::SamplingParams p;
    p.n_ctx = n_ctx; p.max_new = max_new; p.temperature = 0.0f;
    return p;
}

static myai::Model *load_text() {
    myai::Error e;
    myai::Model *m = myai::load_model(write_tmp("myai_v_ok.gguf", "GGUFxxxxxxxx"), e);
    CHECK(m != nullptr);
    return m;
}

static myai::Model *load_vision() {
    myai::Model *m = load_text();
    myai::Error e;
    CHECK(myai::load_mmproj(m, write_tmp("myai_v_mmproj.gguf", "GGUFyyyy"), 4, e));
    CHECK(m->vision);
    return m;
}

static const std::string M = "<__media__>";

static void marker_is_exposed() { CHECK(myai::media_marker() == M); }

static void mmproj_loads_and_is_freed_with_the_model() {
    myai::Model *m = load_vision();
    myai::free_model(m);
    CHECK(g_stub.mtmd_freed == 1);
}

static void mmproj_that_is_not_gguf_is_rejected() {
    myai::Model *m = load_text();
    myai::Error e;
    CHECK(!myai::load_mmproj(m, write_tmp("myai_v_bad.gguf", "nope"), 4, e));
    CHECK(e.code == myai::ERR_INVALID_MODEL);
    CHECK(!m->vision);
    CHECK(!myai::load_mmproj(m, "/tmp/does_not_exist_myai.gguf", 4, e));
    CHECK(e.code == myai::ERR_INVALID_MODEL);
    myai::free_model(m);
}

static void mmproj_init_failure_keeps_text_usable() {
    myai::Model *m = load_text();
    g_stub.mtmd_init_fails = true;
    myai::Error e;
    CHECK(!myai::load_mmproj(m, write_tmp("myai_v_mmproj.gguf", "GGUFyyyy"), 4, e));
    CHECK(e.code == myai::ERR_FAILED);
    CHECK(!m->vision);
    g_stub.script = {"ok"};
    myai::Session *s = myai::create_session(m, "hi", params());
    myai::Error pe;
    CHECK(myai::prefill(s, pe));
    myai::free_session(s);
    myai::free_model(m);
}

static void mmproj_without_vision_is_rejected_and_freed() {
    myai::Model *m = load_text();
    g_stub.mtmd_vision = false;
    myai::Error e;
    CHECK(!myai::load_mmproj(m, write_tmp("myai_v_mmproj.gguf", "GGUFyyyy"), 4, e));
    CHECK(e.code == myai::ERR_NO_VISION);
    CHECK(g_stub.mtmd_freed == 1);
    CHECK(!m->vision);
    myai::free_model(m);
}

static void reloading_mmproj_frees_the_old_one() {
    myai::Model *m = load_vision();
    myai::Error e;
    CHECK(myai::load_mmproj(m, write_tmp("myai_v_mmproj.gguf", "GGUFyyyy"), 4, e));
    CHECK(g_stub.mtmd_freed == 1);
    myai::free_model(m);
    CHECK(g_stub.mtmd_freed == 2);
}

static void images_without_projector_are_refused() {
    myai::Model *m = load_text();
    myai::Session *s = myai::create_session(m, M + "\nwhat?", params(), {"/tmp/a.jpg"});
    myai::Error e;
    CHECK(!myai::prefill(s, e));
    CHECK(e.code == myai::ERR_NO_VISION);
    CHECK(g_stub.bitmaps_made == 0);
    myai::free_session(s);
    myai::free_model(m);
}

static void marker_count_mismatch_is_refused() {
    myai::Model *m = load_vision();
    myai::Session *s = myai::create_session(m, "no marker here", params(), {"/tmp/a.jpg"});
    myai::Error e;
    CHECK(!myai::prefill(s, e));
    CHECK(e.code == myai::ERR_FAILED);
    CHECK(g_stub.bitmaps_made == 0);
    myai::free_session(s);
    myai::free_model(m);
}

static void image_generation_continues_at_the_right_positions() {
    myai::Model *m = load_vision();
    g_stub.script = {"a", "cat"};
    // text(5) + image(10) + text(5) = 20 positions
    myai::Session *s = myai::create_session(m, "A" + M + "B", params(), {"/tmp/a.jpg"});
    std::string all, c;
    myai::Error e;
    CHECK(myai::prefill(s, e));
    CHECK(g_stub.eval_calls == 3);
    CHECK(s->n_past == 20);
    while (myai::next_chunk(s, c)) all += c;
    CHECK(all == "acat");
    CHECK(s->status == myai::ERR_NONE);
    // each generated token is fed back at the next free position: 20, then 21
    CHECK(g_stub.batch_positions.size() == 2);
    CHECK(g_stub.batch_positions.size() == 2 && g_stub.batch_positions[0] == 20 && g_stub.batch_positions[1] == 21);
    CHECK(g_stub.bitmaps_made == 1 && g_stub.bitmaps_freed == 1);
    CHECK(g_stub.chunks_freed == 1);
    CHECK(g_stub.decode_calls == g_stub.batch_ext_decodes);  // image session never used the legacy decode path
    myai::free_session(s);
    myai::free_model(m);
}

static void two_images_are_both_read_and_freed() {
    myai::Model *m = load_vision();
    g_stub.script = {"x"};
    myai::Session *s = myai::create_session(m, M + "\n" + M + "\ndiff?", params(), {"/tmp/a.jpg", "/tmp/b.jpg"});
    myai::Error e;
    CHECK(myai::prefill(s, e));
    CHECK(g_stub.bitmaps_made == 2);
    myai::free_session(s);
    CHECK(g_stub.bitmaps_freed == 2);
    myai::free_model(m);
}

static void unreadable_image_fails_cleanly() {
    myai::Model *m = load_vision();
    g_stub.unreadable_image = true;
    myai::Session *s = myai::create_session(m, M + "\nq", params(), {"/tmp/a.jpg"});
    myai::Error e;
    CHECK(!myai::prefill(s, e));
    CHECK(e.code == myai::ERR_IMAGE_FAILED);
    CHECK(g_stub.ctx_created == 0);
    myai::free_session(s);
    myai::free_model(m);
}

static void video_is_refused() {
    myai::Model *m = load_vision();
    g_stub.video_image = true;
    myai::Session *s = myai::create_session(m, M + "\nq", params(), {"/tmp/a.mp4"});
    myai::Error e;
    CHECK(!myai::prefill(s, e));
    CHECK(e.code == myai::ERR_IMAGE_FAILED);
    myai::free_session(s);
    myai::free_model(m);
}

static void tokenize_failure_maps_to_image_failed() {
    myai::Model *m = load_vision();
    g_stub.tokenize_rc = 2;
    myai::Session *s = myai::create_session(m, M + "\nq", params(), {"/tmp/a.jpg"});
    myai::Error e;
    CHECK(!myai::prefill(s, e));
    CHECK(e.code == myai::ERR_IMAGE_FAILED);
    CHECK(g_stub.bitmaps_freed == g_stub.bitmaps_made);
    CHECK(g_stub.chunks_freed == 1);
    myai::free_session(s);
    myai::free_model(m);
}

static void image_chunk_failure_is_an_image_error_text_chunk_failure_is_not() {
    {
        myai::Model *m = load_vision();
        g_stub.eval_fail_at = 1;  // chunk 1 is the image in "A<m>B"
        myai::Session *s = myai::create_session(m, "A" + M + "B", params(), {"/tmp/a.jpg"});
        myai::Error e;
        CHECK(!myai::prefill(s, e));
        CHECK(e.code == myai::ERR_IMAGE_FAILED);
        myai::free_session(s);
        myai::free_model(m);
    }
    g_stub.reset();
    {
        myai::Model *m = load_vision();
        g_stub.eval_fail_at = 0;  // the leading text chunk
        myai::Session *s = myai::create_session(m, "A" + M + "B", params(), {"/tmp/a.jpg"});
        myai::Error e;
        CHECK(!myai::prefill(s, e));
        CHECK(e.code == myai::ERR_FAILED);
        myai::free_session(s);
        myai::free_model(m);
    }
}

static void cancel_between_chunks_stops_encoding() {
    myai::Model *m = load_vision();
    myai::Session *s = myai::create_session(m, "A" + M + "B", params(), {"/tmp/a.jpg"});
    g_stub.on_eval = [&](int idx) { if (idx == 0) myai::cancel(s); };
    myai::Error e;
    CHECK(!myai::prefill(s, e));
    CHECK(e.code == myai::ERR_CANCELLED);
    CHECK(g_stub.eval_calls == 1);  // the image chunk was never encoded
    myai::free_session(s);
    CHECK(g_stub.ctx_freed == g_stub.ctx_created);
    myai::free_model(m);
}

static void cancel_before_start_reads_no_images() {
    myai::Model *m = load_vision();
    myai::Session *s = myai::create_session(m, M + "\nq", params(), {"/tmp/a.jpg"});
    myai::cancel(s);
    myai::Error e;
    CHECK(!myai::prefill(s, e));
    CHECK(e.code == myai::ERR_CANCELLED);
    CHECK(g_stub.bitmaps_made == 0);
    myai::free_session(s);
    myai::free_model(m);
}

static void prompt_with_huge_image_is_too_long() {
    myai::Model *m = load_vision();
    g_stub.image_chunk_tokens = 5000;
    myai::Session *s = myai::create_session(m, M + "\nq", params(4096), {"/tmp/a.jpg"});
    myai::Error e;
    CHECK(!myai::prefill(s, e));
    CHECK(e.code == myai::ERR_PROMPT_TOO_LONG);
    CHECK(g_stub.eval_calls == 0);
    myai::free_session(s);
    myai::free_model(m);
}

int main() {
    RUN(marker_is_exposed);
    RUN(mmproj_loads_and_is_freed_with_the_model);
    RUN(mmproj_that_is_not_gguf_is_rejected);
    RUN(mmproj_init_failure_keeps_text_usable);
    RUN(mmproj_without_vision_is_rejected_and_freed);
    RUN(reloading_mmproj_frees_the_old_one);
    RUN(images_without_projector_are_refused);
    RUN(marker_count_mismatch_is_refused);
    RUN(image_generation_continues_at_the_right_positions);
    RUN(two_images_are_both_read_and_freed);
    RUN(unreadable_image_fails_cleanly);
    RUN(video_is_refused);
    RUN(tokenize_failure_maps_to_image_failed);
    RUN(image_chunk_failure_is_an_image_error_text_chunk_failure_is_not);
    RUN(cancel_between_chunks_stops_encoding);
    RUN(cancel_before_start_reads_no_images);
    RUN(prompt_with_huge_image_is_too_long);
    if (g_failed == 0) std::printf("ALL VISION HOST TESTS PASSED\n");
    else std::printf("%d CHECK(S) FAILED\n", g_failed);
    return g_failed == 0 ? 0 : 1;
}
