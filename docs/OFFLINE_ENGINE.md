# Offline engine (llama.cpp via JNI)

Status: **written and partly unit-tested, never compiled against real llama.cpp and never run on a phone.**
See "What has and has not been verified" below before calling anything here "working".

## Layers
```
ReplyGenerator ─► InferenceEngine (core:inference-api, unchanged contract)
                    └─ LlamaEngine            Kotlin: one inference thread, load/unload/switch, cancel, memory checks,
                       │                      stop sequences, error mapping, trim-memory unload
                       ├─ DeviceInfo          ABI, cores, free/total RAM, trim callbacks (Android in prod, fake in tests)
                       └─ LlamaNative         interface; JniLlamaNative -> LlamaBridge (external funs)
                                                └─ jni_bridge.cpp   marshalling only, no C++ exception crosses JNI
                                                   └─ engine_core.cpp  JNI-free logic over the llama.cpp C API
```
`engine_core.{h,cpp}` has no JNI so it can be tested on a normal computer. `text_utils.h` holds the UTF-8 helper.

## Lifecycle and threading
* One model at a time. `load(id)` unloads the previous model. `generate()` also loads/switches by itself if the
  requested model is not the loaded one, so a chat that uses another model just works.
* Every native call except `cancel` runs on one thread (`llama-inference`) and is serialised by a mutex.
* A reply = a *session*: `createSession` (cheap) → `prefill` (tokenize, allocate context, process prompt; **cancellable**)
  → `next` repeatedly (complete UTF-8 chunks) → `status` → `free`. A fresh llama context is created per reply and freed
  after it (simple and leak-resistant; see "Performance" for the cost).
* **Cancellation**: cancelling the collector (Stop button) cancels the flow. A watcher coroutine on another dispatcher sets
  the native abort flag immediately, because the inference thread may be blocked inside native code. llama.cpp's abort
  callback stops a running decode; between prompt chunks and between tokens the flag is also checked.
  `Session` makes cancel and free race-free. `load`/`unload` cancel a running reply first, so switching models never
  waits for a long reply (that reply ends with an error message, not a hang).
* **Stop sequences** (`GenerationParams.stopSequences`) are applied in Kotlin by `StopSequenceFilter`, including sequences
  split across tokens. The stop text is never shown.
* **Low memory**: `MemoryGuard` (a) refuses a file larger than 75% of total RAM before loading, (b) after loading,
  refuses if weights + estimated f16 KV cache + 256 MB exceed free RAM, (c) before each reply re-checks KV + overhead.
  Failures become `InferenceError.OutOfMemory` with advice. Native `bad_alloc` and a failed context allocation map to the
  same error. On `onTrimMemory` (RUNNING_CRITICAL or BACKGROUND and deeper) an **idle** model is unloaded; it is never
  unloaded during a reply. These thresholds are heuristics and have **not** been tuned on devices.
* Errors: native error codes (`NativeCodes` ↔ `ErrorCode` in `engine_core.h`) are mapped to `InferenceError` by
  `NativeErrorMapper`. Native logs: only WARN/ERROR are forwarded to logcat; no prompt or reply text is logged.

## JNI contract (LlamaBridge.kt ↔ jni_bridge.cpp)
Strings are UTF-8 `ByteArray`. Handles are `Long` (pointers). `nativeLastError*` holds the last error (mutex-protected).
Order: `nativeLoadModel` → `nativeModelInfo` → per reply `nativeFormatPrompt`, `nativeCreateSession`, `nativePrefill`,
`nativeNext`…, `nativeStatus`, `nativeStats`, `nativeFree` → `nativeFreeModel`. `nativeCancel` is the only call allowed
from another thread. Changing a signature requires changing both files and `LlamaNative`.

## Model compatibility requirements
* **Format**: a single `.gguf` file (magic `GGUF` is checked at import and again before loading).
* **Architecture**: must be supported by the llama.cpp version the app was built with. Mainstream instruct families are
  typically supported (Llama, Mistral, Qwen, Gemma, Phi, SmolLM), but support depends on the pinned tag; an unknown
  architecture produces "architecture is not supported by the llama.cpp version inside the app". Not verified per model.
* **Size**: file ≤ 75% of total RAM (hard refusal). Practical guidance for the 6 GB minimum device: about 1 to 3 billion
  parameters in 4-bit (e.g. Q4_K_M, about 1 to 2 GB). Other llama.cpp quantisations load on the CPU backend; very
  large or `F16`/`F32` files will usually be refused or be unusably slow.
* **Context**: default 2048 tokens (Settings). Clamped to the model's trained length. KV cache grows linearly with it.
* **Chat template**: the template embedded in the GGUF is used when llama.cpp recognises it; otherwise **ChatML** is used,
  which is wrong for models trained on another format (answers degrade; no crash). Prefer instruct models with a template.
* **Not supported**: multi-file split GGUF (`-00001-of-0000N`), LoRA adapters, vision/`mmproj` models (image input is not
  implemented), GPU/Vulkan/NPU (CPU only), non-ARM64 devices (explicit error). Urdu/Roman Urdu quality depends on the model.

## What has and has not been verified
| Item | State |
|---|---|
| `engine_core.cpp` logic (UTF-8 splitting, cancel before/during prefill and generation, cancel from another thread, prompt-too-long, context clamp, OOM mapping, bad_alloc, BOS handling, free safety) | **Run**: `scripts/test-native.sh`, 18 tests, g++ with AddressSanitizer + UBSan, against a **stub** `llama.h` |
| llama.cpp function names/signatures used by `engine_core.cpp` | **Not verified.** The stub was written from my knowledge of the API; no llama.cpp source was available offline. First check: CI build, then the *Native smoke test* workflow |
| `jni_bridge.cpp`, Gradle/CMake changes | **Never compiled** (no NDK, no `jni.h` in the authoring environment) |
| Kotlin sources and the 42 new Kotlin unit tests | **Never compiled or run** (no Kotlin compiler/Gradle offline). Written to be compiled by CI |
| Behaviour on a real phone (speed, RAM thresholds, SIGILL risk of `armv8.2-a+dotprod`, 16 KB page flag) | **Untested** |

## Performance and known limitations
* Each reply creates a new context and **re-processes the whole prompt** (system + history). Long chats get slower to
  start. Reusing the KV cache between replies is the main speed-up still to do (needs `llama_memory_*` API calls that
  vary between llama.cpp versions, so it was not attempted without a compiler).
* Sampling: top-k 40, top-p, temperature, seed; greedy when temperature ≤ 0. No repetition penalty / min-p yet.
* If a reply is stopped because the model was unloaded or switched, it is marked as an error with a short message.
* `MemoryGuard` numbers are estimates (f16 KV, standard transformer; hybrid/SSM models are off).
* `GGML_CPU_ARM_ARCH=armv8.2-a+dotprod` crashes with SIGILL on older ARM64 cores; change it in `CMakeLists.txt` if so.

## Running the checks
```bash
./scripts/test-native.sh                       # needs only g++; runs in a few seconds
gradle :inference:llama:testDebugUnitTest      # Kotlin tests (needs the Android SDK; CI does this)
# real llama.cpp + real model on a PC (or run the "Native smoke test" workflow with a model_url):
./scripts/setup-llama.sh
cmake -S inference/llama/src/test/cpp/smoke -B build/smoke -DCMAKE_BUILD_TYPE=Release
cmake --build build/smoke -j && build/smoke/myai_smoke path/to/model.gguf
```
