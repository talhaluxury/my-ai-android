cmake_minimum_required(VERSION 3.22.1)
project(myai_llama LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# llama.cpp is fetched by scripts/setup-llama.sh (pinned tag) or added as a git submodule here.
set(LLAMA_DIR ${CMAKE_CURRENT_SOURCE_DIR}/llama.cpp)
if(NOT EXISTS ${LLAMA_DIR}/CMakeLists.txt)
    message(FATAL_ERROR "llama.cpp not found at ${LLAMA_DIR}. Run ./scripts/setup-llama.sh first.")
endif()

# Always optimise llama.cpp, even in Debug builds (an unoptimised build is unusably slow).
set(CMAKE_BUILD_TYPE Release CACHE STRING "" FORCE)

set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TOOLS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_SERVER OFF CACHE BOOL "" FORCE)
set(LLAMA_CURL OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
set(GGML_LLAMAFILE OFF CACHE BOOL "" FORCE)
set(GGML_NATIVE OFF CACHE BOOL "" FORCE)
# Minimum supported device is ARM64 with 6 GB RAM; dot-product instructions are present on such
# devices and make quantised matmuls much faster. Change to "armv8-a" if you hit SIGILL.
set(GGML_CPU_ARM_ARCH "armv8.2-a+dotprod" CACHE STRING "" FORCE)

# Image understanding (optional at build time). Builds libmtmd, llama.cpp's multimodal library. Turn it off
# with -DMYAI_ENABLE_VISION=OFF (for example if a newer llama.cpp changes the mtmd API); the app then
# reports clearly that images are not supported. At run time vision still needs a vision GGUF + its mmproj.
option(MYAI_ENABLE_VISION "Build image understanding (libmtmd)" ON)
if(MYAI_ENABLE_VISION)
    set(LLAMA_BUILD_MTMD ON CACHE BOOL "" FORCE)   # standalone libmtmd target, no tools/ tree
    set(MTMD_VIDEO OFF CACHE BOOL "" FORCE)        # video needs an ffmpeg binary: not available on Android
endif()

add_subdirectory(${LLAMA_DIR} ${CMAKE_CURRENT_BINARY_DIR}/llama-build)

add_library(myai_llama SHARED jni_bridge.cpp engine_core.cpp)
target_link_libraries(myai_llama PRIVATE llama log android)
if(MYAI_ENABLE_VISION)
    target_compile_definitions(myai_llama PRIVATE MYAI_VISION=1)
    target_link_libraries(myai_llama PRIVATE mtmd)
endif()
