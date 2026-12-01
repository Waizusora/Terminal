#include "terminal_scrollback.hpp"

#include <cassert>
#include <cstdio>

static VTermScreenCell cell(uint32_t codepoint)
{
    VTermScreenCell value{};
    value.chars[0] = codepoint;
    value.width = 1;
    return value;
}

int main()
{
    TerminalScrollback history(2);
    VTermScreenCell first[] = {cell('a'), cell('b')};
    VTermScreenCell second[] = {cell('c'), cell('d')};
    VTermScreenCell third[] = {cell('e'), cell('f')};

    assert(history.size() == 0);
    assert(history.capacity() == 2);
    assert(history.push(2, first));
    assert(history.push(2, second));
    assert(history.push(2, third));
    assert(history.size() == 2);
    assert(history.at(0) != nullptr);
    assert(history.at(0)->at(0).chars[0] == 'c');
    assert(history.at(1)->at(1).chars[0] == 'f');
    assert(history.at(2) == nullptr);

    VTermScreenCell restored[3]{};
    assert(!history.pop(-1, restored));
    assert(!history.pop(2, nullptr));
    assert(history.size() == 2);
    assert(history.pop(3, restored));
    assert(restored[0].chars[0] == 'e');
    assert(restored[1].chars[0] == 'f');
    assert(restored[2].chars[0] == ' ');
    assert(history.size() == 1);
    assert(history.pop(2, restored));
    assert(restored[0].chars[0] == 'c');
    assert(!history.pop(2, restored));
    assert(!history.push(-1, first));
    assert(!history.push(1, nullptr));

    history.push(2, first);
    history.clear();
    assert(history.size() == 0);

    TerminalScrollback disabled(0);
    assert(!disabled.push(2, first));

    // A resize wider than the stored row pads with blank cells.
    TerminalScrollback resizeHistory(8);
    VTermScreenCell wideRow[] = {cell(0x1F338), cell(0)};
    wideRow[0].width = 2;
    wideRow[1].width = 0;
    assert(resizeHistory.push(2, wideRow));
    VTermScreenCell wider[4]{};
    assert(resizeHistory.pop(4, wider));
    assert(wider[0].chars[0] == 0x1F338 && wider[0].width == 2);
    assert(wider[1].width == 0);
    assert(wider[2].chars[0] == ' ' && wider[2].width == 1);
    assert(wider[3].chars[0] == ' ' && wider[3].width == 1);

    // Narrowing exactly across the leading cell must not leave a broken glyph.
    assert(resizeHistory.push(2, wideRow));
    VTermScreenCell narrower[1]{};
    assert(resizeHistory.pop(1, narrower));
    assert(narrower[0].chars[0] == ' ' && narrower[0].width == 1);

    // If both cells fit, preserve the complete wide glyph and continuation.
    assert(resizeHistory.push(2, wideRow));
    VTermScreenCell sameWidth[2]{};
    assert(resizeHistory.pop(2, sameWidth));
    assert(sameWidth[0].chars[0] == 0x1F338 && sameWidth[0].width == 2);
    assert(sameWidth[1].width == 0);

    // An orphan continuation must be blanked rather than restored as width 0.
    VTermScreenCell orphanContinuation[] = {cell(0), cell('x')};
    orphanContinuation[0].width = 0;
    assert(resizeHistory.push(2, orphanContinuation));
    VTermScreenCell normalized[2]{};
    assert(resizeHistory.pop(2, normalized));
    assert(normalized[0].chars[0] == ' ' && normalized[0].width == 1);
    assert(normalized[1].chars[0] == 'x' && normalized[1].width == 1);

    // A wide lead without a continuation must not occupy two columns.
    VTermScreenCell orphanLead[] = {cell(0x1F338), cell('y')};
    orphanLead[0].width = 2;
    assert(resizeHistory.push(2, orphanLead));
    assert(resizeHistory.pop(2, normalized));
    assert(normalized[0].chars[0] == ' ' && normalized[0].width == 1);
    assert(normalized[1].chars[0] == 'y' && normalized[1].width == 1);

    std::puts("terminal_scrollback: all tests passed");
    return 0;
}
