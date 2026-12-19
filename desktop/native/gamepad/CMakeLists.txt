cmake_minimum_required(VERSION 3.20)
project(solarsim_gamepad LANGUAGES C)

# SDL 3 (zlib licence), only its controller part, inside our one small library: nothing else to install or ship.
set(SDL_VERSION 3.4.22)
set(SDL_SHA256 60311d7eb782ba4db8dcf29c01c25e04071973a464a31dd96016dcdbe3ec9427)

find_package(JNI REQUIRED)

foreach(off SDL_AUDIO SDL_VIDEO SDL_GPU SDL_RENDER SDL_CAMERA SDL_SENSOR SDL_HAPTIC SDL_POWER SDL_DIALOG SDL_TRAY SDL_SHARED
        SDL_TEST_LIBRARY SDL_TESTS SDL_EXAMPLES SDL_INSTALL SDL_DBUS SDL_IBUS SDL_LIBURING SDL_OFFSCREEN SDL_HIDAPI_LIBUSB SDL_METAL)
    set(${off} OFF CACHE BOOL "" FORCE)
endforeach()
# SDL_UNIX_CONSOLE_BUILD: on Linux, SDL otherwise refuses to build without X11 or Wayland
foreach(on SDL_UNIX_CONSOLE_BUILD SDL_STATIC SDL_JOYSTICK SDL_HIDAPI SDL_HIDAPI_JOYSTICK SDL_VIRTUAL_JOYSTICK SDL_LIBUDEV)
    set(${on} ON CACHE BOOL "" FORCE)
endforeach()
set(CMAKE_POSITION_INDEPENDENT_CODE ON)
if(MSVC) # like the Discord library: no Visual C++ redistributable needed
    set(CMAKE_MSVC_RUNTIME_LIBRARY "MultiThreaded$<$<CONFIG:Debug>:Debug>")
endif()

include(FetchContent)
FetchContent_Declare(sdl
    URL https://github.com/libsdl-org/SDL/releases/download/release-${SDL_VERSION}/SDL3-${SDL_VERSION}.tar.gz
    URL_HASH SHA256=${SDL_SHA256}
    DOWNLOAD_EXTRACT_TIMESTAMP TRUE
    EXCLUDE_FROM_ALL)
FetchContent_MakeAvailable(sdl)

add_library(solarsim_gamepad SHARED solarsim_gamepad.c)
target_include_directories(solarsim_gamepad PRIVATE ${JNI_INCLUDE_DIRS})
target_link_libraries(solarsim_gamepad PRIVATE SDL3::SDL3-static)
set_target_properties(solarsim_gamepad PROPERTIES C_VISIBILITY_PRESET hidden)
if(WIN32)
    set_target_properties(solarsim_gamepad PROPERTIES PREFIX "")
elseif(NOT APPLE)
    # SDL's own names stay inside, so another SDL in the process can't be mixed up with it
    target_link_options(solarsim_gamepad PRIVATE -Wl,--exclude-libs,ALL -s)
endif()
