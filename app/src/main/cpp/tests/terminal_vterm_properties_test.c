#include "terminal_vterm_properties.h"

#include <assert.h>
#include <stdio.h>

int main(void)
{
    TerminalVTermProperties properties = { false, false, 0 };
    VTermValue value = { 0 };

    terminal_vterm_properties_init(&properties);
    assert(properties.cursor_visible);
    assert(properties.cursor_blink);
    assert(properties.cursor_shape == VTERM_PROP_CURSORSHAPE_BLOCK);

    value.boolean = 0;
    assert(terminal_vterm_properties_set(VTERM_PROP_CURSORVISIBLE, &value, &properties) == 1);
    assert(!properties.cursor_visible);

    value.boolean = 1;
    assert(terminal_vterm_properties_set(VTERM_PROP_CURSORBLINK, &value, &properties) == 1);
    assert(properties.cursor_blink);

    value.number = VTERM_PROP_CURSORSHAPE_UNDERLINE;
    assert(terminal_vterm_properties_set(VTERM_PROP_CURSORSHAPE, &value, &properties) == 1);
    assert(properties.cursor_shape == VTERM_PROP_CURSORSHAPE_UNDERLINE);

    value.number = VTERM_PROP_CURSORSHAPE_BAR_LEFT;
    assert(terminal_vterm_properties_set(VTERM_PROP_CURSORSHAPE, &value, &properties) == 1);
    assert(properties.cursor_shape == VTERM_PROP_CURSORSHAPE_BAR_LEFT);

    value.number = 99;
    assert(terminal_vterm_properties_set(VTERM_PROP_CURSORSHAPE, &value, &properties) == 0);
    assert(properties.cursor_shape == VTERM_PROP_CURSORSHAPE_BAR_LEFT);

    assert(terminal_vterm_properties_set(VTERM_PROP_ALTSCREEN, &value, &properties) == 0);
    assert(terminal_vterm_properties_set(VTERM_PROP_CURSORVISIBLE, &value, NULL) == 0);
    assert(terminal_vterm_properties_set(VTERM_PROP_CURSORVISIBLE, NULL, &properties) == 0);
    terminal_vterm_properties_init(NULL);

    puts("terminal_vterm_properties: all tests passed");
    return 0;
}
