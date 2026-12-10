// Real-engine smoke test: runs engine_core against REAL llama.cpp and a real (small) GGUF model on a
// normal computer. Usage: myai_smoke <model.gguf> [prompt]. Exit code 0 only if everything checked passed.
// This is the only automated check that the llama.cpp API calls in engine_core.cpp match the real headers
// and behave; run it through the "Native smoke test" workflow or locally (see docs/OFFLINE_ENGINE.md).
#include <cstdio>
#include <string>

#include "engine_core.h"

static int fails = 0;
#define CHECK(c) do { if (!(c)) { std::fprintf(stderr, "FAIL %s:%d %s\n", __FILE__, __LINE__, #c); fails++; } } while (0)

int main(int argc, char **argv) {
    if (argc < 2) { std::fprintf(stderr, "usage: %s model.gguf [prompt]\n", argv[0]); return 2; }
    const std::string path = argv[1];
    // Optional image check: myai_smoke model.gguf --image mmproj.gguf picture.jpg [question]
    const bool image_mode = argc >= 5 && std::string(argv[2]) == "--image";
    const std::string user = image_mode ? (argc > 5 ? argv[5] : "Describe this image in one sentence.")
                                        : (argc > 2 ? argv[2] : "Say hello in one short sentence.");

    myai::Error err;
    myai::Model *m = myai::load_model(path, err);
    if (!m) { std::fprintf(stderr, "load failed (%d): %s\n", err.code, err.message.c_str()); return 1; }
    std::printf("loaded: layers=%lld embd=%lld ctx_train=%lld size=%llu\n", (long long)m->n_layer,
                (long long)m->n_embd, (long long)m->n_ctx_train, (unsigned long long)m->size_bytes);
    CHECK(m->n_layer > 0 && m->n_embd > 0 && m->size_bytes > 0);

    const std::string prompt = myai::format_prompt(m, {"system", "user"}, {"You are a helpful assistant.", user});
    CHECK(!prompt.empty());

    myai::SamplingParams p;
    p.n_ctx = 1024; p.n_threads = 2; p.temperature = 0.0f; p.max_new = 24; p.seed = 1;

    // 1. Normal generation produces text and a clean end.
    {
        myai::Session *s = myai::create_session(m, prompt, p);
        CHECK(s != nullptr && myai::prefill(s, err));
        std::string chunk, all;
        int chunks = 0;
        while (myai::next_chunk(s, chunk)) { all += chunk; chunks++; }
        std::printf("generated %d tokens: %s\n", s->n_gen, all.c_str());
        CHECK(s->n_gen > 0 && !all.empty());
        CHECK(s->status == myai::ERR_NONE);
        myai::free_session(s);
    }
    // 2. Cancel in the middle of generation.
    {
        p.max_new = 200;
        myai::Session *s = myai::create_session(m, prompt, p);
        CHECK(myai::prefill(s, err));
        std::string chunk;
        int n = 0;
        while (myai::next_chunk(s, chunk)) { if (++n == 3) myai::cancel(s); }
        CHECK(s->status == myai::ERR_CANCELLED);
        myai::free_session(s);
    }
    // 3. A prompt larger than the context is rejected cleanly.
    {
        myai::SamplingParams q = p; q.n_ctx = 128;
        myai::Session *s = myai::create_session(m, std::string(4000, 'a'), q);
        CHECK(!myai::prefill(s, err) && err.code == myai::ERR_PROMPT_TOO_LONG);
        myai::free_session(s);
    }
    if (image_mode) {
#ifdef MYAI_VISION
        // 4. Image question through the real libmtmd. The text only proves the pipeline runs end to end; whether
        //    the answer is right is for a person to judge from the printed text.
        CHECK(myai::load_mmproj(m, argv[3], 2, err));
        if (m->vision) {
            const std::string mk = myai::media_marker();
            CHECK(!mk.empty());
            const std::string ip = myai::format_prompt(m, {"system", "user"},
                                                       {"You are a helpful assistant.", mk + "\n" + user});
            p.n_ctx = 2048; p.max_new = 48;
            myai::Session *s = myai::create_session(m, ip, p, {argv[4]});
            CHECK(s != nullptr && myai::prefill(s, err));
            std::string chunk, all;
            while (myai::next_chunk(s, chunk)) all += chunk;
            std::printf("image answer (%d tokens): %s\n", s->n_gen, all.c_str());
            CHECK(s->n_gen > 0 && !all.empty() && s->status == myai::ERR_NONE);
            myai::free_session(s);
        } else {
            std::fprintf(stderr, "mmproj load failed (%d): %s\n", err.code, err.message.c_str());
        }
#else
        std::fprintf(stderr, "built without MYAI_VISION\n");
        fails++;
#endif
    }
    myai::free_model(m);
    if (fails == 0) std::printf("SMOKE OK\n");
    return fails == 0 ? 0 : 1;
}
