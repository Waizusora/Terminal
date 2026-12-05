#include "terminal_cell_attributes.hpp"

#include <cassert>
#include <cstdio>

namespace
{
VTermScreenCellAttrs attrs_with_dhl(unsigned char mode)
{
    VTermScreenCellAttrs attrs{};
    attrs.dhl = mode;
    return attrs;
}
} // namespace

int main()
{
    VTermScreenCellAttrs attrs{};

    assert(terminal_pack_cell_attributes(attrs) == 0);

    attrs.dwl = 1;
    assert(terminal_pack_cell_attributes(attrs) == (1 << 12));

    attrs = {};
    attrs.dhl = 1;
    assert(terminal_pack_cell_attributes(attrs) == (1 << 13));

    attrs = {};
    attrs.dhl = 2;
    assert(terminal_pack_cell_attributes(attrs) == (2 << 13));

    attrs = {};
    attrs.dhl = 3;
    assert(terminal_pack_cell_attributes(attrs) == (3 << 13));

    attrs = {};
    attrs.dwl = 1;
    attrs.dhl = 2;
    attrs.blink = 1;
    attrs.small = 1;
    attrs.underline = 2;
    attrs.baseline = 1;
    const int expected = (1 << 12) | (2 << 13) | (1 << 8) |
        (1 << 9) | 4 | (2 << 6) | (1 << 10);
    assert(terminal_pack_cell_attributes(attrs) == expected);

    // The two DECDHL modes must remain independently recoverable.
    const int top = terminal_pack_cell_attributes(attrs_with_dhl(1));
    const int bottom = terminal_pack_cell_attributes(attrs_with_dhl(2));
    assert(((top >> 13) & 0x3) == 1);
    assert(((bottom >> 13) & 0x3) == 2);

    std::puts("terminal_cell_attributes: all tests passed");
    return 0;
}
