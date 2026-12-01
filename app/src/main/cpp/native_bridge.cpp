#include <jni.h>
#include <algorithm>

#include <cerrno>
#include <cstdlib>
#include <stdlib.h>
#include <cstring>
#include <fcntl.h>
#include <signal.h>
#include <string>
#include <sys/ioctl.h>
#include <sys/types.h>
#include <sys/wait.h>
#include <termios.h>
#include <unistd.h>
#include <mutex>
#include <unordered_map>
#include <memory>
#include <vector>
#include <sstream>
#include <deque>
#include <vterm.h>
#include "terminal_scrollback.hpp"
#include "terminal_vterm_properties.h"

namespace {
std::mutex child_mutex;
std::unordered_map<int, pid_t> child_processes;

struct TerminalScreen {
    VTerm* term = nullptr;
    VTermScreen* screen = nullptr;
    TerminalVTermProperties properties{};
    TerminalScrollback scrollback{2000};
    bool alternate_screen = false;
    std::mutex mutex;
    int rows = 24;
    int columns = 80;
    ~TerminalScreen() {
        if (term != nullptr) vterm_free(term);
    }
};
std::mutex screen_map_mutex;
std::unordered_map<jlong, std::shared_ptr<TerminalScreen>> terminal_screens;
jlong next_screen_id = 1;

std::vector<jchar> utf8_to_utf16(const std::string& input) {
    std::vector<jchar> output;
    output.reserve(input.size());
    size_t i = 0;
    while (i < input.size()) {
        const unsigned char first = static_cast<unsigned char>(input[i++]);
        uint32_t codepoint = 0xFFFD;
        size_t continuation = 0;
        if (first < 0x80) {
            codepoint = first;
        } else if ((first & 0xE0) == 0xC0) {
            codepoint = first & 0x1F;
            continuation = 1;
        } else if ((first & 0xF0) == 0xE0) {
            codepoint = first & 0x0F;
            continuation = 2;
        } else if ((first & 0xF8) == 0xF0) {
            codepoint = first & 0x07;
            continuation = 3;
        }
        bool valid = i + continuation <= input.size();
        for (size_t n = 0; valid && n < continuation; ++n) {
            const unsigned char next = static_cast<unsigned char>(input[i++]);
            if ((next & 0xC0) != 0x80) {
                valid = false;
                break;
            }
            codepoint = (codepoint << 6) | (next & 0x3F);
        }
        if (!valid || codepoint > 0x10FFFF ||
            (codepoint >= 0xD800 && codepoint <= 0xDFFF)) {
            codepoint = 0xFFFD;
        }
        if (codepoint <= 0xFFFF) {
            output.push_back(static_cast<jchar>(codepoint));
        } else {
            codepoint -= 0x10000;
            output.push_back(static_cast<jchar>(0xD800 + (codepoint >> 10)));
            output.push_back(static_cast<jchar>(0xDC00 + (codepoint & 0x3FF)));
        }
    }
    return output;
}

std::shared_ptr<TerminalScreen> find_screen(jlong id) {
    std::lock_guard<std::mutex> lock(screen_map_mutex);
    const auto found = terminal_screens.find(id);
    return found == terminal_screens.end() ? nullptr : found->second;
}

void throw_io(JNIEnv* env, const char* operation) {
    const int error = errno;
    std::string message(operation);
    message += ": ";
    message += std::strerror(error);
    jclass type = env->FindClass("java/io/IOException");
    if (type != nullptr) env->ThrowNew(type, message.c_str());
}

int screen_set_term_property(VTermProp prop, VTermValue* value, void* user) {
    auto* state = static_cast<TerminalScreen*>(user);
    if (state == nullptr || value == nullptr) return 0;
    if (prop == VTERM_PROP_ALTSCREEN) {
        state->alternate_screen = value->boolean != 0;
        return 1;
    }
    return terminal_vterm_properties_set(prop, value, &state->properties);
}

int screen_scrollback_push(int columns, const VTermScreenCell* cells, void* user) {
    auto* state = static_cast<TerminalScreen*>(user);
    return state != nullptr && !state->alternate_screen &&
        state->scrollback.push(columns, cells) ? 1 : 0;
}

int screen_scrollback_pop(int columns, VTermScreenCell* cells, void* user) {
    auto* state = static_cast<TerminalScreen*>(user);
    return state != nullptr && !state->alternate_screen &&
        state->scrollback.pop(columns, cells) ? 1 : 0;
}

int screen_scrollback_clear(void* user) {
    auto* state = static_cast<TerminalScreen*>(user);
    if (state == nullptr || state->alternate_screen) return 0;
    state->scrollback.clear();
    return 1;
}

void append_utf8(std::string& output, uint32_t cp) {
    if (cp == 0 || cp == UINT32_MAX) return;
    if (cp > 0x10FFFF || (cp >= 0xD800 && cp <= 0xDFFF)) cp = 0xFFFD;
    if (cp <= 0x7F) {
        output.push_back(static_cast<char>(cp));
    } else if (cp <= 0x7FF) {
        output.push_back(static_cast<char>(0xC0 | (cp >> 6)));
        output.push_back(static_cast<char>(0x80 | (cp & 0x3F)));
    } else if (cp <= 0xFFFF) {
        output.push_back(static_cast<char>(0xE0 | (cp >> 12)));
        output.push_back(static_cast<char>(0x80 | ((cp >> 6) & 0x3F)));
        output.push_back(static_cast<char>(0x80 | (cp & 0x3F)));
    } else {
        output.push_back(static_cast<char>(0xF0 | (cp >> 18)));
        output.push_back(static_cast<char>(0x80 | ((cp >> 12) & 0x3F)));
        output.push_back(static_cast<char>(0x80 | ((cp >> 6) & 0x3F)));
        output.push_back(static_cast<char>(0x80 | (cp & 0x3F)));
    }
}
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_waizusora_terminal_NativeBridge_nativeVersion(JNIEnv* env, jobject) {
    return env->NewStringUTF("terminal-native-pty/0.2.0");
}

extern "C" JNIEXPORT jint JNICALL
Java_com_waizusora_terminal_NativeBridge_nativeStart(
    JNIEnv* env, jobject, jstring root_value, jstring home_value, jint rows, jint columns) {
    if (root_value == nullptr || home_value == nullptr || rows < 1 || columns < 1) {
        errno = EINVAL;
        throw_io(env, "nativeStart");
        return -1;
    }

    const char* root_chars = env->GetStringUTFChars(root_value, nullptr);
    const char* home_chars = env->GetStringUTFChars(home_value, nullptr);
    if (root_chars == nullptr || home_chars == nullptr) {
        if (root_chars != nullptr) env->ReleaseStringUTFChars(root_value, root_chars);
        if (home_chars != nullptr) env->ReleaseStringUTFChars(home_value, home_chars);
        return -1;
    }
    const std::string root(root_chars);
    const std::string home(home_chars);
    env->ReleaseStringUTFChars(root_value, root_chars);
    env->ReleaseStringUTFChars(home_value, home_chars);

    const int master = posix_openpt(O_RDWR | O_NOCTTY | O_CLOEXEC);
    if (master < 0) {
        throw_io(env, "posix_openpt");
        return -1;
    }
    if (grantpt(master) != 0 || unlockpt(master) != 0) {
        const int error = errno;
        close(master);
        errno = error;
        throw_io(env, "prepare PTY");
        return -1;
    }

    char* slave_name = ptsname(master);
    if (slave_name == nullptr) {
        const int error = errno;
        close(master);
        errno = error;
        throw_io(env, "ptsname");
        return -1;
    }

    struct winsize size {};
    size.ws_row = static_cast<unsigned short>(rows);
    size.ws_col = static_cast<unsigned short>(columns);
    ioctl(master, TIOCSWINSZ, &size);

    const pid_t child = fork();
    if (child < 0) {
        const int error = errno;
        close(master);
        errno = error;
        throw_io(env, "fork");
        return -1;
    }
    if (child == 0) {
        close(master);
        if (setsid() < 0) _exit(126);
        const int slave = open(slave_name, O_RDWR);
        if (slave < 0) _exit(126);
        ioctl(slave, TIOCSCTTY, 0);
        dup2(slave, STDIN_FILENO);
        dup2(slave, STDOUT_FILENO);
        dup2(slave, STDERR_FILENO);
        if (slave > STDERR_FILENO) close(slave);

        setenv("HOME", home.c_str(), 1);
        setenv("PREFIX", root.c_str(), 1);
        setenv("TMPDIR", (root + "/tmp").c_str(), 1);
        setenv("TERM", "xterm-256color", 1);
        setenv("LANG", "C.UTF-8", 1);
        setenv("PATH", (root + "/bin:" + root + "/usr/bin:/system/bin:/system/xbin").c_str(), 1);
        chdir(home.c_str());

        const std::string zsh = root + "/bin/zsh";
        if (access(zsh.c_str(), X_OK) == 0) {
            execl(zsh.c_str(), "zsh", "-l", static_cast<char*>(nullptr));
        }
        execl("/system/bin/sh", "sh", static_cast<char*>(nullptr));
        _exit(127);
    }

    {
        std::lock_guard<std::mutex> lock(child_mutex);
        child_processes[master] = child;
    }
    return master;
}

extern "C" JNIEXPORT jint JNICALL
Java_com_waizusora_terminal_NativeBridge_nativeRead(
    JNIEnv* env, jobject, jint fd, jbyteArray destination) {
    if (fd < 0 || destination == nullptr) return -1;
    const jsize capacity = env->GetArrayLength(destination);
    if (capacity == 0) return 0;
    jbyte* bytes = env->GetByteArrayElements(destination, nullptr);
    if (bytes == nullptr) return -1;
    ssize_t count;
    do {
        count = read(fd, bytes, static_cast<size_t>(capacity));
    } while (count < 0 && errno == EINTR);
    env->ReleaseByteArrayElements(destination, bytes, count > 0 ? 0 : JNI_ABORT);
    if (count < 0 && (errno == EIO || errno == EBADF)) return -1;
    return static_cast<jint>(count);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_waizusora_terminal_NativeBridge_nativeWrite(
    JNIEnv* env, jobject, jint fd, jbyteArray source) {
    if (fd < 0 || source == nullptr) return -1;
    const jsize length = env->GetArrayLength(source);
    jbyte* bytes = env->GetByteArrayElements(source, nullptr);
    if (bytes == nullptr) return -1;
    jsize offset = 0;
    while (offset < length) {
        const ssize_t count = write(fd, bytes + offset, static_cast<size_t>(length - offset));
        if (count < 0 && errno == EINTR) continue;
        if (count <= 0) {
            const int error = errno;
            env->ReleaseByteArrayElements(source, bytes, JNI_ABORT);
            errno = error;
            throw_io(env, "PTY write");
            return offset;
        }
        offset += static_cast<jsize>(count);
    }
    env->ReleaseByteArrayElements(source, bytes, JNI_ABORT);
    return offset;
}

extern "C" JNIEXPORT void JNICALL
Java_com_waizusora_terminal_NativeBridge_nativeResize(
    JNIEnv* env, jobject, jint fd, jint rows, jint columns) {
    if (fd < 0 || rows < 1 || columns < 1) return;
    struct winsize size {};
    size.ws_row = static_cast<unsigned short>(rows);
    size.ws_col = static_cast<unsigned short>(columns);
    if (ioctl(fd, TIOCSWINSZ, &size) != 0) throw_io(env, "PTY resize");
}

extern "C" JNIEXPORT void JNICALL
Java_com_waizusora_terminal_NativeBridge_nativeClose(JNIEnv*, jobject, jint fd) {
    if (fd < 0) return;
    pid_t child = -1;
    {
        std::lock_guard<std::mutex> lock(child_mutex);
        const auto found = child_processes.find(fd);
        if (found != child_processes.end()) {
            child = found->second;
            child_processes.erase(found);
        }
    }
    close(fd);
    if (child > 0) {
        kill(-child, SIGHUP);
        kill(child, SIGHUP);
        int status = 0;
        bool exited = false;
        for (int attempt = 0; attempt < 50; ++attempt) {
            const pid_t result = waitpid(child, &status, WNOHANG);
            if (result == child || (result < 0 && errno == ECHILD)) {
                exited = true;
                break;
            }
            if (result < 0 && errno != EINTR) break;
            usleep(10000);
        }
        if (!exited) {
            kill(-child, SIGKILL);
            kill(child, SIGKILL);
            while (waitpid(child, &status, 0) < 0 && errno == EINTR) {}
        }
    }
}


extern "C" JNIEXPORT jlong JNICALL
Java_com_waizusora_terminal_NativeBridge_nativeScreenCreate(
    JNIEnv* env, jobject, jint rows, jint columns) {
    if (rows < 1 || columns < 1 || rows > 500 || columns > 500) {
        errno = EINVAL;
        throw_io(env, "nativeScreenCreate");
        return 0;
    }
    auto state = std::make_shared<TerminalScreen>();
    state->rows = rows;
    state->columns = columns;
    state->term = vterm_new(rows, columns);
    if (state->term == nullptr) {
        errno = ENOMEM;
        throw_io(env, "vterm_new");
        return 0;
    }
    vterm_set_utf8(state->term, 1);
    state->screen = vterm_obtain_screen(state->term);
    terminal_vterm_properties_init(&state->properties);
    VTermScreenCallbacks callbacks{};
    callbacks.settermprop = screen_set_term_property;
    callbacks.sb_pushline = screen_scrollback_push;
    callbacks.sb_popline = screen_scrollback_pop;
    callbacks.sb_clear = screen_scrollback_clear;
    vterm_screen_set_callbacks(state->screen, &callbacks, state.get());
    vterm_screen_set_damage_merge(state->screen, VTERM_DAMAGE_ROW);
    vterm_screen_enable_altscreen(state->screen, 1);
    std::lock_guard<std::mutex> lock(screen_map_mutex);
    const jlong id = next_screen_id++;
    terminal_screens.emplace(id, std::move(state));
    return id;
}

extern "C" JNIEXPORT jint JNICALL
Java_com_waizusora_terminal_NativeBridge_nativeScreenFeed(
    JNIEnv* env, jobject, jlong id, jbyteArray data) {
    auto state = find_screen(id);
    if (!state || data == nullptr) return -1;
    const jsize length = env->GetArrayLength(data);
    jbyte* bytes = env->GetByteArrayElements(data, nullptr);
    if (bytes == nullptr) return -1;
    size_t consumed = 0;
    {
        std::lock_guard<std::mutex> lock(state->mutex);
        consumed = vterm_input_write(state->term,
            reinterpret_cast<const char*>(bytes), static_cast<size_t>(length));
        vterm_screen_flush_damage(state->screen);
    }
    env->ReleaseByteArrayElements(data, bytes, JNI_ABORT);
    return static_cast<jint>(consumed);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_waizusora_terminal_NativeBridge_nativeScreenSnapshot(
    JNIEnv* env, jobject, jlong id) {
    auto state = find_screen(id);
    if (!state) return env->NewStringUTF("");
    std::string output;
    {
        std::lock_guard<std::mutex> lock(state->mutex);
        output.reserve(static_cast<size_t>(state->rows) *
                       (static_cast<size_t>(state->columns) + 1));
        std::vector<char> line(static_cast<size_t>(state->columns) * 4 + 16);
        for (int row = 0; row < state->rows; ++row) {
            VTermRect rect{row, row + 1, 0, state->columns};
            const size_t count = vterm_screen_get_text(
                state->screen, line.data(), line.size(), rect);
            output.append(line.data(), count);
            if (row + 1 < state->rows) output.push_back('\n');
        }
    }
    const std::vector<jchar> utf16 = utf8_to_utf16(output);
    return env->NewString(utf16.data(), static_cast<jsize>(utf16.size()));
}


static jint color_to_argb(const VTermScreen* screen, VTermColor color) {
    if (VTERM_COLOR_IS_DEFAULT_FG(&color)) return static_cast<jint>(0xFFABB2BFu);
    if (VTERM_COLOR_IS_DEFAULT_BG(&color)) return static_cast<jint>(0xFF282C34u);
    vterm_screen_convert_color_to_rgb(screen, &color);
    return static_cast<jint>(0xFF000000u |
        (static_cast<uint32_t>(color.rgb.red) << 16) |
        (static_cast<uint32_t>(color.rgb.green) << 8) |
        static_cast<uint32_t>(color.rgb.blue));
}

extern "C" JNIEXPORT jintArray JNICALL
Java_com_waizusora_terminal_NativeBridge_nativeScreenCells(
    JNIEnv* env, jobject, jlong id) {
    auto state = find_screen(id);
    if (!state) return env->NewIntArray(0);
    std::vector<jint> values;
    {
        std::lock_guard<std::mutex> lock(state->mutex);
        const int rows = state->rows;
        const int columns = state->columns;
        VTermPos cursor{0, 0};
        vterm_state_get_cursorpos(vterm_obtain_state(state->term), &cursor);
        values.reserve(7 + static_cast<size_t>(rows) * columns * 5);
        values.insert(values.end(), {rows, columns, cursor.row, cursor.col,
            state->properties.cursor_visible ? 1 : 0,
            state->properties.cursor_shape,
            state->properties.cursor_blink ? 1 : 0});
        for (int row = 0; row < rows; ++row) {
            for (int col = 0; col < columns; ++col) {
                VTermScreenCell cell{};
                const bool exists = vterm_screen_get_cell(state->screen, VTermPos{row, col}, &cell) != 0;
                uint32_t cp = exists ? cell.chars[0] : 0;
                if (cp == 0) cp = ' ';
                jint fg = static_cast<jint>(0xFFABB2BFu);
                jint bg = static_cast<jint>(0xFF282C34u);
                jint attrs = 0;
                jint width = 1;
                if (exists) {
                    fg = color_to_argb(state->screen, cell.fg);
                    bg = color_to_argb(state->screen, cell.bg);
                    attrs = (cell.attrs.bold ? 1 : 0) | (cell.attrs.italic ? 2 : 0) |
                        (cell.attrs.underline ? 4 : 0) | (cell.attrs.strike ? 8 : 0) |
                        (cell.attrs.reverse ? 16 : 0) | (cell.attrs.conceal ? 32 : 0);
                    width = cell.width;
                }
                if (attrs & 16) std::swap(fg, bg);
                if (attrs & 32) fg = bg;
                values.insert(values.end(), {static_cast<jint>(cp), fg, bg, attrs, width});
            }
        }
    }
    jintArray result = env->NewIntArray(static_cast<jsize>(values.size()));
    if (result != nullptr && !values.empty())
        env->SetIntArrayRegion(result, 0, static_cast<jsize>(values.size()), values.data());
    return result;
}

extern "C" JNIEXPORT jobjectArray JNICALL
Java_com_waizusora_terminal_NativeBridge_nativeScreenGlyphs(JNIEnv* env, jobject, jlong id) {
    auto state = find_screen(id);
    jclass string_class = env->FindClass("java/lang/String");
    if (string_class == nullptr) return nullptr;
    if (!state) return env->NewObjectArray(0, string_class, nullptr);
    std::vector<std::string> glyphs;
    {
        std::lock_guard<std::mutex> lock(state->mutex);
        glyphs.reserve(static_cast<std::size_t>(state->rows) * state->columns);
        for (int row = 0; row < state->rows; ++row) {
            for (int column = 0; column < state->columns; ++column) {
                VTermScreenCell cell{};
                std::string glyph;
                if (vterm_screen_get_cell(state->screen, VTermPos{row, column}, &cell)) {
                    for (uint32_t cp : cell.chars) {
                        if (cp == 0) break;
                        append_utf8(glyph, cp);
                    }
                }
                glyphs.push_back(std::move(glyph));
            }
        }
    }
    jobjectArray result = env->NewObjectArray(static_cast<jsize>(glyphs.size()), string_class, nullptr);
    if (result == nullptr) return nullptr;
    for (std::size_t index = 0; index < glyphs.size(); ++index) {
        const std::vector<jchar> utf16 = utf8_to_utf16(glyphs[index]);
        jstring value = env->NewString(utf16.data(), static_cast<jsize>(utf16.size()));
        if (value == nullptr) return nullptr;
        env->SetObjectArrayElement(result, static_cast<jsize>(index), value);
        env->DeleteLocalRef(value);
    }
    return result;
}
extern "C" JNIEXPORT jstring JNICALL
Java_com_waizusora_terminal_NativeBridge_nativeScreenScrollback(
    JNIEnv* env, jobject, jlong id, jint maxLines) {
    auto state = find_screen(id);
    if (!state || maxLines <= 0) return env->NewStringUTF("");
    std::string output;
    {
        std::lock_guard<std::mutex> lock(state->mutex);
        const std::size_t count = std::min(
            state->scrollback.size(), static_cast<std::size_t>(maxLines));
        const std::size_t first = state->scrollback.size() - count;
        for (std::size_t rowIndex = first; rowIndex < state->scrollback.size(); ++rowIndex) {
            const auto* row = state->scrollback.at(rowIndex);
            if (row == nullptr) continue;
            std::size_t last = row->size();
            while (last > 0) {
                const uint32_t cp = (*row)[last - 1].chars[0];
                if (cp != 0 && cp != ' ') break;
                --last;
            }
            for (std::size_t column = 0; column < last; ++column) {
                for (uint32_t cp : (*row)[column].chars) {
                    if (cp == 0) break;
                    append_utf8(output, cp);
                }
            }
            if (rowIndex + 1 < state->scrollback.size()) output.push_back('\\n');
        }
    }
    const std::vector<jchar> utf16 = utf8_to_utf16(output);
    return env->NewString(utf16.data(), static_cast<jsize>(utf16.size()));
}

extern "C" JNIEXPORT void JNICALL
Java_com_waizusora_terminal_NativeBridge_nativeScreenResize(
    JNIEnv* env, jobject, jlong id, jint rows, jint columns) {
    auto state = find_screen(id);
    if (!state || rows < 1 || columns < 1 || rows > 500 || columns > 500) return;
    std::lock_guard<std::mutex> lock(state->mutex);
    state->rows = rows;
    state->columns = columns;
    vterm_set_size(state->term, rows, columns);
    vterm_screen_flush_damage(state->screen);
}

extern "C" JNIEXPORT void JNICALL
Java_com_waizusora_terminal_NativeBridge_nativeScreenDestroy(
    JNIEnv*, jobject, jlong id) {
    std::lock_guard<std::mutex> lock(screen_map_mutex);
    terminal_screens.erase(id);
}
