#include "terminal_vterm_properties.h"

#include <stddef.h>

void terminal_vterm_properties_init(TerminalVTermProperties *properties)
{
    if (properties == NULL)
        return;

    properties->cursor_visible = true;
    properties->cursor_blink = true;
    properties->cursor_shape = VTERM_PROP_CURSORSHAPE_BLOCK;
}

int terminal_vterm_properties_set(VTermProp prop, VTermValue *value, void *user)
{
    TerminalVTermProperties *properties = (TerminalVTermProperties *)user;

    if (properties == NULL || value == NULL)
        return 0;

    switch (prop) {
    case VTERM_PROP_CURSORVISIBLE:
        properties->cursor_visible = value->boolean != 0;
        return 1;
    case VTERM_PROP_CURSORBLINK:
        properties->cursor_blink = value->boolean != 0;
        return 1;
    case VTERM_PROP_CURSORSHAPE:
        switch (value->number) {
        case VTERM_PROP_CURSORSHAPE_BLOCK:
        case VTERM_PROP_CURSORSHAPE_UNDERLINE:
        case VTERM_PROP_CURSORSHAPE_BAR_LEFT:
            properties->cursor_shape = value->number;
            return 1;
        default:
            return 0;
        }
    default:
        return 0;
    }
}
