#include <jni.h>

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

namespace {
std::mutex child_mutex;
std::unordered_map<int, pid_t> child_processes;

void throw_io(JNIEnv* env, const char* operation) {
    const int error = errno;
    std::string message(operation);
    message += ": ";
    message += std::strerror(error);
    jclass type = env->FindClass("java/io/IOException");
    if (type != nullptr) env->ThrowNew(type, message.c_str());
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
        setenv("TERM", "dumb", 1);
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
