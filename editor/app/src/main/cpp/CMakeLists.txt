# Subtitle otomatis: whisper.cpp di HP. Sumber whisper.cpp diambil saat rakitan (lihat editor/uji/ambil_whisper.sh)
# ke folder whisper/ di sebelah berkas ini.
cmake_minimum_required(VERSION 3.22.1)
project(racikwhisper)

set(CMAKE_CXX_STANDARD 17)
set(W ${CMAKE_CURRENT_SOURCE_DIR}/whisper)

if (NOT EXISTS ${W}/src/whisper.cpp)
    message(FATAL_ERROR "Sumber whisper.cpp belum ada di ${W}. Jalankan editor/uji/ambil_whisper.sh dulu.")
endif ()

set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
set(GGML_NATIVE OFF CACHE BOOL "" FORCE)
set(GGML_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(GGML_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)

find_library(LOG_LIB log)
include(FetchContent)

function(rakit nama)
    add_library(${nama} SHARED ${W}/src/whisper.cpp ${CMAKE_CURRENT_SOURCE_DIR}/racik_whisper.cpp)
    target_compile_definitions(${nama} PUBLIC GGML_USE_CPU)
    target_compile_definitions(${nama} PRIVATE WHISPER_VERSION="racik")
    target_include_directories(${nama} PRIVATE ${W}/include ${W}/src ${W}/ggml/include)
    target_compile_options(${nama} PRIVATE -O3 -fvisibility=hidden -ffunction-sections -fdata-sections)
    target_link_options(${nama} PRIVATE -Wl,--gc-sections -Wl,--exclude-libs,ALL)
    if (${nama} STREQUAL "racikwhisper_fp16")
        target_compile_options(${nama} PRIVATE -march=armv8.2-a+fp16)
    endif ()
    target_link_libraries(${nama} ${LOG_LIB} android ggml)
endfunction()

FetchContent_Declare(ggml SOURCE_DIR ${W}/ggml)
FetchContent_MakeAvailable(ggml)

rakit(racikwhisper)
