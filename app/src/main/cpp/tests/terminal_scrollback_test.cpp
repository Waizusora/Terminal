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
    std::puts("terminal_scrollback: all tests passed");
    return 0;
}
