cmake_minimum_required(VERSION 3.22.1)
project(terminal_native LANGUAGES C CXX)

include(FetchContent)
FetchContent_Declare(
    libvterm_source
    GIT_REPOSITORY https://github.com/neovim/libvterm.git
    GIT_TAG 934bc2fbf21800ac3458a499df8820ca5fb45fd3
    GIT_SHALLOW FALSE
)
FetchContent_GetProperties(libvterm_source)
if(NOT libvterm_source_POPULATED)
    FetchContent_Populate(libvterm_source)
endif()

set(LIBVTERM_DIR ${libvterm_source_SOURCE_DIR})
add_library(vterm STATIC
    ${LIBVTERM_DIR}/src/encoding.c
    ${LIBVTERM_DIR}/src/keyboard.c
    ${LIBVTERM_DIR}/src/mouse.c
    ${LIBVTERM_DIR}/src/parser.c
    ${LIBVTERM_DIR}/src/pen.c
    ${LIBVTERM_DIR}/src/screen.c
    ${LIBVTERM_DIR}/src/state.c
    ${LIBVTERM_DIR}/src/unicode.c
    ${LIBVTERM_DIR}/src/vterm.c
)
set_target_properties(vterm PROPERTIES
    C_STANDARD 11
    C_STANDARD_REQUIRED ON
    POSITION_INDEPENDENT_CODE ON
)
target_include_directories(vterm PUBLIC ${LIBVTERM_DIR}/include)
target_include_directories(vterm PRIVATE ${LIBVTERM_DIR}/src)

add_library(terminal_native SHARED native_bridge.cpp)
target_compile_features(terminal_native PRIVATE cxx_std_20)
find_library(log-lib log)
target_link_libraries(terminal_native vterm ${log-lib})
