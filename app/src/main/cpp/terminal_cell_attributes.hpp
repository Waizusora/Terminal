#ifndef TERMINAL_CELL_ATTRIBUTES_HPP
#define TERMINAL_CELL_ATTRIBUTES_HPP

#include <vterm.h>

// Keep this layout synchronized with TerminalCellLayout.kt. These bits are
// the stable JNI representation consumed by the Kotlin renderer.
inline int terminal_pack_cell_attributes(const VTermScreenCellAttrs& attrs)
{
    return (attrs.bold ? 1 : 0) |
        (attrs.italic ? 2 : 0) |
        (attrs.underline ? 4 : 0) |
        (attrs.strike ? 8 : 0) |
        (attrs.reverse ? 16 : 0) |
        (attrs.conceal ? 32 : 0) |
        ((static_cast<int>(attrs.underline) & 0x3) << 6) |
        (attrs.blink ? (1 << 8) : 0) |
        (attrs.small ? (1 << 9) : 0) |
        ((static_cast<int>(attrs.baseline) & 0x3) << 10) |
        (attrs.dwl ? (1 << 12) : 0) |
        ((static_cast<int>(attrs.dhl) & 0x3) << 13);
}

#endif
