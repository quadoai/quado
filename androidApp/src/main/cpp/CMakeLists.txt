# Quado's model on the phone (docs/quado-model-training.md, Stage F): llama.cpp built in, one shared library.
# The llama.cpp source lives beside the project like the model (gradle.properties quado.llamaSrc, pinned commit in its QUADO_PIN).
cmake_minimum_required(VERSION 3.22)
project(quadollama C CXX)
set(CMAKE_CXX_STANDARD 17)

if(NOT DEFINED QUADO_LLAMA_SRC OR NOT EXISTS "${QUADO_LLAMA_SRC}/include/llama.h")
    message(FATAL_ERROR "llama.cpp source not found at '${QUADO_LLAMA_SRC}' (gradle.properties quado.llamaSrc)")
endif()

set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_COMMON OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TOOLS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_SERVER OFF CACHE BOOL "" FORCE)
set(LLAMA_CURL OFF CACHE BOOL "" FORCE)
set(GGML_NATIVE OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
# KleidiAI would be fetched from the network at build time; ggml's own repacked Q4_0 kernels are used instead.
set(GGML_CPU_KLEIDIAI OFF CACHE BOOL "" FORCE)
if(ANDROID_ABI STREQUAL "arm64-v8a")
    # Dot product instructions (most phones since 2018); LlamaNative checks for them before loading this library.
    set(GGML_CPU_ARM_ARCH "armv8.2-a+dotprod" CACHE STRING "" FORCE)
endif()

add_subdirectory("${QUADO_LLAMA_SRC}" llama-build)

add_library(quadollama SHARED quado_llama.cpp)
target_link_libraries(quadollama llama log)
