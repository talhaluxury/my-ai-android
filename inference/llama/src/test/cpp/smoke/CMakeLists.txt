# Usage: myai_smoke model.gguf [prompt]   or   myai_smoke model.gguf --image mmproj.gguf picture.jpg [question]
# Host build of the real engine core + real llama.cpp, for the smoke test only (not part of the APK build).
#   ./scripts/setup-llama.sh
#   cmake -S inference/llama/src/test/cpp/smoke -B build/smoke -DCMAKE_BUILD_TYPE=Release
#   cmake --build build/smoke -j && build/smoke/myai_smoke path/to/model.gguf
cmake_minimum_required(VERSION 3.22)
project(myai_smoke LANGUAGES C CXX)
set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

set(MAIN_CPP ${CMAKE_CURRENT_SOURCE_DIR}/../../../main/cpp)
set(LLAMA_DIR ${MAIN_CPP}/llama.cpp)
if(NOT EXISTS ${LLAMA_DIR}/CMakeLists.txt)
    message(FATAL_ERROR "llama.cpp not found at ${LLAMA_DIR}. Run ./scripts/setup-llama.sh first.")
endif()

set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TOOLS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_SERVER OFF CACHE BOOL "" FORCE)
set(LLAMA_CURL OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
option(MYAI_ENABLE_VISION "Also compile and test the image path (libmtmd)" ON)
if(MYAI_ENABLE_VISION)
    set(LLAMA_BUILD_MTMD ON CACHE BOOL "" FORCE)
    set(MTMD_VIDEO OFF CACHE BOOL "" FORCE)
endif()
add_subdirectory(${LLAMA_DIR} ${CMAKE_CURRENT_BINARY_DIR}/llama-build)

add_executable(myai_smoke native_smoke.cpp ${MAIN_CPP}/engine_core.cpp)
target_include_directories(myai_smoke PRIVATE ${MAIN_CPP})
target_link_libraries(myai_smoke PRIVATE llama)
if(MYAI_ENABLE_VISION)
    target_compile_definitions(myai_smoke PRIVATE MYAI_VISION=1)
    target_link_libraries(myai_smoke PRIVATE mtmd)
endif()
