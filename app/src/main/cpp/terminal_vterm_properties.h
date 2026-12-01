#ifndef TERMINAL_VTERM_PROPERTIES_H
#define TERMINAL_VTERM_PROPERTIES_H

#include <stdbool.h>
#include <vterm.h>

#ifdef __cplusplus
extern "C" {
#endif

typedef struct TerminalVTermProperties {
    bool cursor_visible;
    bool cursor_blink;
    int cursor_shape;
} TerminalVTermProperties;

void terminal_vterm_properties_init(TerminalVTermProperties *properties);
int terminal_vterm_properties_set(VTermProp prop, VTermValue *value, void *user);

#ifdef __cplusplus
}
#endif

#endif
