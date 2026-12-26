cmake_minimum_required(VERSION 3.22.1)
project("maqi_guard" LANGUAGES CXX)

add_library(
    maqi_guard
    SHARED
    maqi_guard.cpp
)

target_compile_features(maqi_guard PRIVATE cxx_std_17)

target_compile_options(
    maqi_guard
    PRIVATE
    -O2
    -fvisibility=hidden
    -fvisibility-inlines-hidden
    -ffunction-sections
    -fdata-sections
    -Wall
    -Wextra
)

target_link_options(
    maqi_guard
    PRIVATE
    -Wl,--gc-sections
    -Wl,-z,max-page-size=16384
    -Wl,--exclude-libs,ALL
)
