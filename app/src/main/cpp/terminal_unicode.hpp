#ifndef TERMINAL_UNICODE_HPP
#define TERMINAL_UNICODE_HPP

#include <cstdint>
#include <string>
#include <vector>

template <typename Unit>
std::vector<Unit> terminal_decode_utf8(const std::string& input) {
    std::vector<Unit> output;
    output.reserve(input.size());
    std::size_t index = 0;
    while (index < input.size()) {
        const auto first = static_cast<std::uint8_t>(input[index]);
        std::uint32_t codepoint = 0xFFFD;
        std::size_t length = 0;
        std::uint32_t minimum = 0;
        if (first <= 0x7F) {
            codepoint = first;
            length = 1;
        } else if (first >= 0xC2 && first <= 0xDF) {
            codepoint = first & 0x1F;
            length = 2;
            minimum = 0x80;
        } else if (first >= 0xE0 && first <= 0xEF) {
            codepoint = first & 0x0F;
            length = 3;
            minimum = 0x800;
        } else if (first >= 0xF0 && first <= 0xF4) {
            codepoint = first & 0x07;
            length = 4;
            minimum = 0x10000;
        }
        if (length == 0) {
            ++index;
            codepoint = 0xFFFD;
        } else if (length == 1) {
            ++index;
        } else {
            std::size_t consumed = 1;
            while (consumed < length && index + consumed < input.size()) {
                const auto next = static_cast<std::uint8_t>(input[index + consumed]);
                if ((next & 0xC0) != 0x80) break;
                codepoint = (codepoint << 6) | (next & 0x3F);
                ++consumed;
            }
            index += consumed;
            if (consumed != length || codepoint < minimum || codepoint > 0x10FFFF ||
                (codepoint >= 0xD800 && codepoint <= 0xDFFF)) {
                codepoint = 0xFFFD;
            }
        }
        if (codepoint <= 0xFFFF) {
            output.push_back(static_cast<Unit>(codepoint));
        } else {
            codepoint -= 0x10000;
            output.push_back(static_cast<Unit>(0xD800 + (codepoint >> 10)));
            output.push_back(static_cast<Unit>(0xDC00 + (codepoint & 0x3FF)));
        }
    }
    return output;
}

#endif
