cmake_minimum_required(VERSION 3.20)
project(solarsim_discord LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_CXX_EXTENSIONS OFF)

set(DISCORD_SOCIAL_SDK_DIR "" CACHE PATH "Path to Discord Social SDK root")
if(NOT DISCORD_SOCIAL_SDK_DIR OR NOT EXISTS "${DISCORD_SOCIAL_SDK_DIR}/include/discordpp.h")
    message(FATAL_ERROR "DISCORD_SOCIAL_SDK_DIR must point to a valid Discord Social SDK containing include/discordpp.h (got: '${DISCORD_SOCIAL_SDK_DIR}')")
endif()

find_package(JNI REQUIRED)

add_library(solarsim_discord SHARED solarsim_discord.cpp)
set_target_properties(solarsim_discord PROPERTIES
    PREFIX ""
    OUTPUT_NAME "solarsim_discord"
)

target_include_directories(solarsim_discord PRIVATE
    ${JNI_INCLUDE_DIRS}
    "${DISCORD_SOCIAL_SDK_DIR}/include"
)

target_link_libraries(solarsim_discord PRIVATE
    "${DISCORD_SOCIAL_SDK_DIR}/lib/release/discord_partner_sdk.lib"
)

if(MSVC)
    target_compile_options(solarsim_discord PRIVATE /EHsc /utf-8 /W3)
endif()
