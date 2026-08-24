/**
 * ALSA PCM capture helper for Vex Screen Recorder.
 *
 * Compile for Android with the NDK (r27+):
 *   aarch64-linux-android21-clang -O2 -static -o alsa_capture alsa_capture.c
 *
 * This binary is pushed to the device (e.g. /data/local/tmp/) and launched
 * through `su -c /data/local/tmp/alsa_capture` to read raw 16-bit PCM frames
 * from the ALSA capture device and write them to stdout. Vex reads stdout
 * from the su process.
 *
 * When the device's `cat(1)` inside `su`'s mount namespace can't access the
 * ALSA device node, this helper is a minimal alternative that opens the
 * device directly, bypassing any shell-sandboxing issues.
 *
 * Usage:
 *   alsa_capture /dev/snd/pcmC0D0c
 *
 * Output: raw 16-bit little-endian PCM, 48 kHz, stereo, infinite stream.
 * Exit:  on SIGINT/SIGTERM or read error.
 */

#include <errno.h>
#include <fcntl.h>
#include <signal.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>

static volatile int keep_running = 1;

static void handle_signal(int sig) {
    (void)sig;
    keep_running = 0;
}

int main(int argc, char *argv[]) {
    if (argc < 2) {
        fprintf(stderr, "Usage: %s <pcm_device_path>\n", argv[0]);
        return 1;
    }

    const char *device = argv[1];
    int fd = open(device, O_RDONLY);
    if (fd < 0) {
        fprintf(stderr, "Failed to open %s: %s\n", device, strerror(errno));
        return 1;
    }

    signal(SIGINT, handle_signal);
    signal(SIGTERM, handle_signal);

    unsigned char buf[4096];
    ssize_t n;

    while (keep_running) {
        n = read(fd, buf, sizeof(buf));
        if (n <= 0) {
            if (n < 0 && errno == EINTR) continue;
            break;
        }
        n = write(STDOUT_FILENO, buf, (size_t)n);
        if (n < 0) break;
    }

    close(fd);
    return 0;
}