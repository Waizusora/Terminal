cmake_minimum_required(VERSION 3.22.1)
project(terminal_native LANGUAGES C CXX)

# Terminal-owned C modules use C17 by default. Vendored libvterm is
# deliberately compiled against its upstream C99 baseline.
set(CMAKE_C_STANDARD 17)
set(CMAKE_C_STANDARD_REQUIRED ON)
set(CMAKE_C_EXTENSIONS OFF)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_CXX_EXTENSIONS OFF)

set(LIBVTERM_DIR ${CMAKE_CURRENT_SOURCE_DIR}/third_party/libvterm)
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
    C_STANDARD 99
    C_STANDARD_REQUIRED ON
    C_EXTENSIONS OFF
    POSITION_INDEPENDENT_CODE ON
)
target_include_directories(vterm PUBLIC ${LIBVTERM_DIR}/include)
target_include_directories(vterm PRIVATE ${LIBVTERM_DIR}/src)

add_library(terminal_native SHARED
    native_bridge.cpp
    terminal_vterm_properties.c
)
target_compile_features(terminal_native PRIVATE cxx_std_20)
find_library(log-lib log)
target_link_libraries(terminal_native vterm ${log-lib})
