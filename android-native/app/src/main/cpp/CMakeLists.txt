cmake_minimum_required(VERSION 3.22.1)
project(tinyasr_studio LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# Prebuilt static library compiled from https://github.com/dkaraush/tinyasr
# cargo build --release --features c-api --target aarch64-linux-android
set(TINYASR_ROOT "${CMAKE_CURRENT_SOURCE_DIR}/prebuilt/${ANDROID_ABI}")
set(TINYASR_INC "${CMAKE_CURRENT_SOURCE_DIR}/include")

add_library(tinyasr_static STATIC IMPORTED)
set_target_properties(tinyasr_static PROPERTIES
    IMPORTED_LOCATION "${TINYASR_ROOT}/libtinyasr.a"
)

add_library(tinyasr_jni SHARED tinyasr_jni.cpp)

target_include_directories(tinyasr_jni PRIVATE "${TINYASR_INC}")

target_link_libraries(tinyasr_jni
    tinyasr_static
    android
    log
    m
    dl
)
