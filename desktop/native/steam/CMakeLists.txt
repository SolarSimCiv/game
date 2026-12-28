cmake_minimum_required(VERSION 3.20)
project(solarsim_steam LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_CXX_EXTENSIONS OFF)

set(STEAMWORKS_SDK_DIR "" CACHE PATH "Path to extracted Steamworks SDK root (containing public/steam/steam_api.h)")
set(STEAM_TARGET_ARCH "x64" CACHE STRING "Target architecture: x64 or arm64")

if(NOT STEAMWORKS_SDK_DIR OR NOT EXISTS "${STEAMWORKS_SDK_DIR}/public/steam/steam_api.h")
    message(FATAL_ERROR "STEAMWORKS_SDK_DIR must point to a valid Steamworks SDK containing public/steam/steam_api.h (got: '${STEAMWORKS_SDK_DIR}')")
endif()

find_package(JNI REQUIRED)

add_library(solarsim_steam SHARED solarsim_steam.cpp)

target_include_directories(solarsim_steam PRIVATE
    ${JNI_INCLUDE_DIRS}
    "${STEAMWORKS_SDK_DIR}/public/steam"
)

if(WIN32)
    set_target_properties(solarsim_steam PROPERTIES
        PREFIX ""
        OUTPUT_NAME "solarsim_steam"
    )
    if(STEAM_TARGET_ARCH STREQUAL "arm64")
        message(FATAL_ERROR "Steamworks SDK 1.65 does not ship a windows-arm64 steam_api library.")
    endif()
    set(STEAM_API_LIB "${STEAMWORKS_SDK_DIR}/redistributable_bin/win64/steam_api64.lib")
elseif(APPLE)
    set_target_properties(solarsim_steam PROPERTIES
        OUTPUT_NAME "solarsim_steam"
        BUILD_RPATH "@loader_path"
        INSTALL_RPATH "@loader_path"
        BUILD_WITH_INSTALL_RPATH TRUE
    )
    set(STEAM_API_LIB "${STEAMWORKS_SDK_DIR}/redistributable_bin/osx/libsteam_api.dylib")
else()
    set_target_properties(solarsim_steam PROPERTIES
        OUTPUT_NAME "solarsim_steam"
        BUILD_RPATH "$ORIGIN"
        INSTALL_RPATH "$ORIGIN"
        BUILD_WITH_INSTALL_RPATH TRUE
    )
    if(STEAM_TARGET_ARCH STREQUAL "arm64")
        set(STEAM_API_LIB "${STEAMWORKS_SDK_DIR}/redistributable_bin/linuxarm64/libsteam_api.so")
    else()
        set(STEAM_API_LIB "${STEAMWORKS_SDK_DIR}/redistributable_bin/linux64/libsteam_api.so")
    endif()
endif()

if(NOT EXISTS "${STEAM_API_LIB}")
    message(FATAL_ERROR "Expected Steamworks library missing for arch '${STEAM_TARGET_ARCH}': '${STEAM_API_LIB}'")
endif()

target_link_libraries(solarsim_steam PRIVATE "${STEAM_API_LIB}")

if(MSVC)
    target_compile_options(solarsim_steam PRIVATE /EHsc /utf-8 /W3)
else()
    target_compile_options(solarsim_steam PRIVATE -Wall -Wextra -O2)
endif()
