# SolarSimCiv XR native core: OpenXR 1.1 + Filament.
#   Android (NDK, arm64-v8a): libsolarsim_xr.so, loaded by XrActivity (Quest and Android XR flavors)
#   Windows (MSVC, x64):      solarsim_xr.dll, loaded by XrDesktopMain (SteamVR, Quest Link, Virtual Desktop...)
#
# Dependencies are prebuilt and live outside the repo (never committed). Point at them with:
#   SSXR_DEPS_DIR        a folder holding the layout below (default: ../../xr-deps, beside the repos), or each one:
#   FILAMENT_DIR         Filament release for the target (filament-windows/ or filament-android/filament/)
#   FILAMENT_TOOLS_DIR   a host Filament bin/ with matc (default: SSXR_DEPS_DIR/filament-windows|linux|mac/bin)
#   OPENXR_DIR           OpenXR loader: openxr-windows/ (Khronos release zip) or openxr-android/ (unpacked AAR)
#   ENABLE_META_PLATFORM ON + META_PLATFORM_SDK_DIR: Meta Horizon Platform SDK (quest flavor only)
cmake_minimum_required(VERSION 3.22)
project(solarsim_xr LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)

option(ENABLE_META_PLATFORM "Build the Meta Horizon Platform SDK bridge (quest flavor)" OFF)
option(SSXR_BUILD_TESTS "Build the host tests (Windows)" ON)

get_filename_component(_default_deps "${CMAKE_CURRENT_SOURCE_DIR}/../../xr-deps" ABSOLUTE)
set(SSXR_DEPS_DIR "${_default_deps}" CACHE PATH "Folder with the prebuilt Filament / OpenXR packages")
if(ANDROID)
    set(_fil "${SSXR_DEPS_DIR}/filament-android/filament")
    set(_oxr "${SSXR_DEPS_DIR}/openxr-android")
else()
    set(_fil "${SSXR_DEPS_DIR}/filament-windows")
    set(_oxr "${SSXR_DEPS_DIR}/openxr-windows")
endif()
set(FILAMENT_DIR "${_fil}" CACHE PATH "Filament release for the target platform")
if(CMAKE_HOST_WIN32)
    set(_tools "${SSXR_DEPS_DIR}/filament-windows/bin")
elseif(CMAKE_HOST_APPLE)
    set(_tools "${SSXR_DEPS_DIR}/filament-mac/bin")
else()
    set(_tools "${SSXR_DEPS_DIR}/filament-linux/bin")
endif()
set(FILAMENT_TOOLS_DIR "${_tools}" CACHE PATH "Host Filament tools (matc)")
set(OPENXR_DIR "${_oxr}" CACHE PATH "OpenXR loader package")
foreach(_d FILAMENT_DIR OPENXR_DIR)
    if(NOT EXISTS "${${_d}}")
        message(FATAL_ERROR "${_d} not found at ${${_d}}: see the top of xr-native/CMakeLists.txt")
    endif()
endforeach()

# ---- Filament ----
if(ANDROID)
    set(FILAMENT_LIB_DIR "${FILAMENT_DIR}/lib/${ANDROID_ABI}")
else()
    if(CMAKE_BUILD_TYPE STREQUAL "Debug")
        set(FILAMENT_LIB_DIR "${FILAMENT_DIR}/lib/x86_64/mdd")
    else()
        set(FILAMENT_LIB_DIR "${FILAMENT_DIR}/lib/x86_64/md")
    endif()
    set(CMAKE_MSVC_RUNTIME_LIBRARY "MultiThreaded$<$<CONFIG:Debug>:Debug>DLL")
endif()
set(SSXR_FILAMENT_LIBS gltfio_core filament backend filabridge filaflat geometry ibl-lite ktxreader image
    basis_transcoder dracodec meshoptimizer mikktspace uberarchive uberzlib zstd stb smol-v shaders utils abseil)
if(WIN32)
    list(APPEND SSXR_FILAMENT_LIBS bluegl bluevk)
else()
    list(APPEND SSXR_FILAMENT_LIBS bluevk perfetto)
endif()
add_library(ssxr_filament INTERFACE)
target_include_directories(ssxr_filament INTERFACE "${FILAMENT_DIR}/include")
set(_fil_paths "")
foreach(_l IN LISTS SSXR_FILAMENT_LIBS)
    if(WIN32)
        set(_p "${FILAMENT_LIB_DIR}/${_l}.lib")
    else()
        set(_p "${FILAMENT_LIB_DIR}/lib${_l}.a")
    endif()
    if(EXISTS "${_p}")
        list(APPEND _fil_paths "${_p}")
    endif()
endforeach()
if(ANDROID)
    target_link_libraries(ssxr_filament INTERFACE -Wl,--start-group ${_fil_paths} -Wl,--end-group EGL GLESv3 android log)
else()
    target_link_libraries(ssxr_filament INTERFACE ${_fil_paths} opengl32 gdi32 user32 shlwapi)
endif()

# ---- OpenXR loader ----
add_library(ssxr_openxr INTERFACE)
if(ANDROID)
    target_include_directories(ssxr_openxr INTERFACE "${OPENXR_DIR}/prefab/modules/headers/include")
    target_link_libraries(ssxr_openxr INTERFACE "${OPENXR_DIR}/prefab/modules/openxr_loader/libs/android.${ANDROID_ABI}/libopenxr_loader.so")
    target_compile_definitions(ssxr_openxr INTERFACE XR_USE_PLATFORM_ANDROID XR_USE_GRAPHICS_API_OPENGL_ES)
else()
    target_include_directories(ssxr_openxr INTERFACE "${OPENXR_DIR}/include")
    target_link_libraries(ssxr_openxr INTERFACE "${OPENXR_DIR}/x64/lib/openxr_loader.lib")
    target_compile_definitions(ssxr_openxr INTERFACE XR_USE_PLATFORM_WIN32 XR_USE_GRAPHICS_API_OPENGL)
endif()

# ---- materials: compiled with the host matc, embedded in the library ----
set(SSXR_MATERIALS planet lit_color glow ring vertex_color star)
set(_matc "${FILAMENT_TOOLS_DIR}/matc${CMAKE_EXECUTABLE_SUFFIX}")
if(CMAKE_HOST_WIN32)
    set(_matc "${FILAMENT_TOOLS_DIR}/matc.exe")
endif()
if(NOT EXISTS "${_matc}")
    message(FATAL_ERROR "matc not found at ${_matc} (set FILAMENT_TOOLS_DIR to a host Filament bin/)")
endif()
set(_mat_out "${CMAKE_CURRENT_BINARY_DIR}/materials")
file(MAKE_DIRECTORY "${_mat_out}")
if(ANDROID)
    set(_mat_platform mobile)
else()
    set(_mat_platform desktop)
endif()
set(_filamats "")
foreach(_m IN LISTS SSXR_MATERIALS)
    set(_src "${CMAKE_CURRENT_SOURCE_DIR}/materials/${_m}.mat")
    set(_dst "${_mat_out}/${_m}.filamat")
    add_custom_command(OUTPUT "${_dst}"
        COMMAND "${_matc}" -a opengl -p ${_mat_platform} -o "${_dst}" "${_src}"
        DEPENDS "${_src}" VERBATIM COMMENT "matc ${_m}.mat")
    list(APPEND _filamats "${_dst}")
endforeach()
add_custom_command(OUTPUT "${_mat_out}/ssxr_materials.cpp" "${_mat_out}/ssxr_materials.h"
    COMMAND "${CMAKE_COMMAND}" -DOUT_DIR=${_mat_out} -DIN_DIR=${_mat_out} "-DNAMES=${SSXR_MATERIALS}"
            -P "${CMAKE_CURRENT_SOURCE_DIR}/cmake/embed_materials.cmake"
    DEPENDS ${_filamats} "${CMAKE_CURRENT_SOURCE_DIR}/cmake/embed_materials.cmake" VERBATIM COMMENT "embedding materials")

# ---- the core (everything but the platform entry points): shared by the library and the host tests ----
add_library(ssxr_core STATIC
    src/gfx_context.cpp
    src/hud_quad.cpp
    src/meshes.cpp
    src/solar_scene.cpp
    src/world_snapshot.cpp
    src/xr_app.cpp
    src/xr_input.cpp
    src/xr_session.cpp
    "${_mat_out}/ssxr_materials.cpp")
target_include_directories(ssxr_core PUBLIC include src "${_mat_out}")
target_link_libraries(ssxr_core PUBLIC ssxr_filament ssxr_openxr)
if(MSVC)
    target_compile_options(ssxr_core PUBLIC /W3 /permissive- /Zc:__cplusplus /bigobj)
    target_compile_definitions(ssxr_core PUBLIC NOMINMAX WIN32_LEAN_AND_MEAN _CRT_SECURE_NO_WARNINGS)
else()
    target_compile_options(ssxr_core PUBLIC -Wall -Wno-unused-parameter -fvisibility=hidden)
endif()

# ---- the JNI library ----
find_package(JNI QUIET)
add_library(solarsim_xr SHARED src/jni_bridge.cpp)
target_link_libraries(solarsim_xr PRIVATE ssxr_core)
if(NOT ANDROID)
    if(JNI_FOUND)
        target_include_directories(solarsim_xr PRIVATE ${JNI_INCLUDE_DIRS})
    else()
        message(FATAL_ERROR "No JDK found for jni.h: set JAVA_HOME")
    endif()
    # the loader DLL goes beside ours
    add_custom_command(TARGET solarsim_xr POST_BUILD
        COMMAND "${CMAKE_COMMAND}" -E copy_if_different "${OPENXR_DIR}/x64/bin/openxr_loader.dll" "$<TARGET_FILE_DIR:solarsim_xr>")
else()
    target_link_options(solarsim_xr PRIVATE -Wl,--no-undefined -Wl,-z,max-page-size=16384)
endif()

if(ENABLE_META_PLATFORM)
    if(NOT META_PLATFORM_SDK_DIR OR NOT EXISTS "${META_PLATFORM_SDK_DIR}/Include/OVR_Platform.h")
        message(FATAL_ERROR "ENABLE_META_PLATFORM needs META_PLATFORM_SDK_DIR with Include/OVR_Platform.h (Meta Horizon Platform SDK, never committed)")
    endif()
    target_sources(solarsim_xr PRIVATE src/meta_platform.cpp)
    target_include_directories(solarsim_xr PRIVATE "${META_PLATFORM_SDK_DIR}/Include")
    target_compile_definitions(solarsim_xr PRIVATE SSXR_META_PLATFORM=1)
    target_link_libraries(solarsim_xr PRIVATE "${META_PLATFORM_SDK_DIR}/Android/libs/${ANDROID_ABI}/libovrplatformloader.so")
endif()

# ---- host tests: maths, snapshot parsing and an offscreen render of a sample system (Windows, no headset needed) ----
if(SSXR_BUILD_TESTS AND NOT ANDROID)
    add_executable(ssxr_tests tests/ssxr_tests.cpp)
    target_link_libraries(ssxr_tests PRIVATE ssxr_core)
    add_custom_command(TARGET ssxr_tests POST_BUILD
        COMMAND "${CMAKE_COMMAND}" -E copy_if_different "${OPENXR_DIR}/x64/bin/openxr_loader.dll" "$<TARGET_FILE_DIR:ssxr_tests>")
endif()

# Optional Social SDK JNI bridge; proprietary SDK is provided out-of-repo.
if(ANDROID AND DISCORD_SOCIAL_SDK_DIR
        AND EXISTS "${DISCORD_SOCIAL_SDK_DIR}/include/discordpp.h")
    add_subdirectory("${CMAKE_CURRENT_LIST_DIR}/../app/src/main/cpp"
        "${CMAKE_CURRENT_BINARY_DIR}/discord-social")
endif()
