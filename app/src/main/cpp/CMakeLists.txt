cmake_minimum_required(VERSION 3.20)
project(solarsim_discord_android LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_CXX_EXTENSIONS OFF)

set(DISCORD_SOCIAL_SDK_DIR "" CACHE PATH "Extracted local Discord Social SDK root")
if(NOT EXISTS "${DISCORD_SOCIAL_SDK_DIR}/include/discordpp.h")
    message(FATAL_ERROR "Discord SDK header missing from ${DISCORD_SOCIAL_SDK_DIR}")
endif()
if(NOT EXISTS "${DISCORD_SOCIAL_SDK_DIR}/jni/${ANDROID_ABI}/libdiscord_partner_sdk.so")
    message(FATAL_ERROR "Discord SDK native library missing for ${ANDROID_ABI}")
endif()

add_library(discord_partner_sdk SHARED IMPORTED)
set_target_properties(discord_partner_sdk PROPERTIES IMPORTED_LOCATION
    "${DISCORD_SOCIAL_SDK_DIR}/jni/${ANDROID_ABI}/libdiscord_partner_sdk.so")
add_library(solarsim_discord_jni SHARED solarsim_discord_android.cpp)
target_include_directories(solarsim_discord_jni PRIVATE
    "${DISCORD_SOCIAL_SDK_DIR}/include")
target_link_libraries(solarsim_discord_jni PRIVATE discord_partner_sdk log android)
