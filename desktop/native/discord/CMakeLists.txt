cmake_minimum_required(VERSION 3.20)
project(solarsim_discord LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_CXX_EXTENSIONS OFF)

set(DISCORD_SOCIAL_SDK_DIR "" CACHE PATH "Path to Discord Social SDK root")
set(DISCORD_TARGET_ARCH "x64" CACHE STRING "Target architecture: x64 or arm64")

if(NOT DISCORD_SOCIAL_SDK_DIR OR NOT EXISTS "${DISCORD_SOCIAL_SDK_DIR}/include/discordpp.h")
    message(FATAL_ERROR "DISCORD_SOCIAL_SDK_DIR must point to a valid Discord Social SDK containing include/discordpp.h (got: '${DISCORD_SOCIAL_SDK_DIR}')")
endif()

find_package(JNI REQUIRED)

add_library(solarsim_discord SHARED solarsim_discord.cpp)

target_include_directories(solarsim_discord PRIVATE
    ${JNI_INCLUDE_DIRS}
    "${DISCORD_SOCIAL_SDK_DIR}/include"
)

if(WIN32)
    set_target_properties(solarsim_discord PROPERTIES
        PREFIX ""
        OUTPUT_NAME "solarsim_discord"
    )
    if(DISCORD_TARGET_ARCH STREQUAL "arm64")
        set(DISCORD_PARTNER_SDK_LIB "${DISCORD_SOCIAL_SDK_DIR}/lib/release/arm64/discord_partner_sdk.lib")
    else()
        set(DISCORD_PARTNER_SDK_LIB "${DISCORD_SOCIAL_SDK_DIR}/lib/release/discord_partner_sdk.lib")
    endif()
elseif(APPLE)
    set_target_properties(solarsim_discord PROPERTIES
        OUTPUT_NAME "solarsim_discord"
        BUILD_RPATH "@loader_path"
        INSTALL_RPATH "@loader_path"
        BUILD_WITH_INSTALL_RPATH TRUE
    )
    set(DISCORD_PARTNER_SDK_LIB "${DISCORD_SOCIAL_SDK_DIR}/lib/release/libdiscord_partner_sdk.dylib")
else()
    set_target_properties(solarsim_discord PROPERTIES
        OUTPUT_NAME "solarsim_discord"
        BUILD_RPATH "$ORIGIN"
        INSTALL_RPATH "$ORIGIN"
        BUILD_WITH_INSTALL_RPATH TRUE
    )
    if(DISCORD_TARGET_ARCH STREQUAL "arm64")
        set(DISCORD_PARTNER_SDK_LIB "${DISCORD_SOCIAL_SDK_DIR}/lib/release/arm64/libdiscord_partner_sdk.so")
    else()
        set(DISCORD_PARTNER_SDK_LIB "${DISCORD_SOCIAL_SDK_DIR}/lib/release/libdiscord_partner_sdk.so")
    endif()
endif()

if(NOT EXISTS "${DISCORD_PARTNER_SDK_LIB}")
    message(FATAL_ERROR "Expected Discord partner SDK library missing for arch '${DISCORD_TARGET_ARCH}': '${DISCORD_PARTNER_SDK_LIB}'")
endif()

target_link_libraries(solarsim_discord PRIVATE "${DISCORD_PARTNER_SDK_LIB}")

if(MSVC)
    target_compile_options(solarsim_discord PRIVATE /EHsc /utf-8 /W3)
else()
    target_compile_options(solarsim_discord PRIVATE -Wall -Wextra -O2)
endif()
