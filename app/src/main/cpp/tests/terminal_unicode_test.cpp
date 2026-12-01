#include "terminal_unicode.hpp"

#include <cassert>
#include <cstdint>
#include <cstdio>
#include <string>
#include <vector>

static std::vector<std::uint16_t> decode(const std::string& input) {
    return terminal_decode_utf8<std::uint16_t>(input);
}

int main() {
    assert((decode("A") == std::vector<std::uint16_t>{0x0041}));
    assert((decode("\xC3\xA9") == std::vector<std::uint16_t>{0x00E9}));
    assert((decode("\xE2\x82\xAC") == std::vector<std::uint16_t>{0x20AC}));
    assert((decode("\xF0\x9F\x8C\xB8") == std::vector<std::uint16_t>{0xD83C, 0xDF38}));
    assert((decode("\xC0\xAF") == std::vector<std::uint16_t>{0xFFFD, 0xFFFD}));
    assert((decode("\xED\xA0\x80") == std::vector<std::uint16_t>{0xFFFD}));
    assert((decode("\xF4\x90\x80\x80") == std::vector<std::uint16_t>{0xFFFD}));
    assert((decode(std::string("\xE2\x82", 2)) == std::vector<std::uint16_t>{0xFFFD}));
    assert((decode("\xE2\x28\xA1") == std::vector<std::uint16_t>{0xFFFD, 0x0028, 0xFFFD}));
    assert((decode("\x80\xBF") == std::vector<std::uint16_t>{0xFFFD, 0xFFFD}));
    std::puts("terminal_unicode: all tests passed");
    return 0;
}
