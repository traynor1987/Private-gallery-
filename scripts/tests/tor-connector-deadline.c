/* The connector is unchanged. Advance only the test clock across a scheduling
 * pause. All descriptors, connect results and flags are supplied by the kernel. */
#include <assert.h>
#include <errno.h>
#include <fcntl.h>
#include <stdint.h>
#include <stdio.h>
#include <string.h>
#include <sys/socket.h>
#include <sys/un.h>
#include <time.h>
#include <unistd.h>
static int pause_at_wait, pause_after_connect, elapsed_pause, last_fd, attempts;
static int observe_connect(int fd, const struct sockaddr *a, socklen_t size) {
  assert(fcntl(fd, F_GETFL) & O_NONBLOCK);
  last_fd = fd;
  ++attempts;
  int result = connect(fd, a, size);
  if (result == 0 && pause_after_connect) elapsed_pause = 1;
  return result;
}
static int observed_clock(clockid_t id, struct timespec *t) {
  int r = clock_gettime(id, t);
  if (r == 0 && elapsed_pause) ++t->tv_sec;
  return r;
}
static int observed_wait(clockid_t id, int flags, const struct timespec *wake, struct timespec *left) {
  assert(id == CLOCK_MONOTONIC && flags == TIMER_ABSTIME);
  if (pause_at_wait) elapsed_pause = 1;
  return clock_nanosleep(id, flags, wake, left);
}
#define connect observe_connect
#define clock_gettime observed_clock
#define clock_nanosleep observed_wait
#include "connector.inc"
#undef connect
#undef clock_gettime
#undef clock_nanosleep
int main(int argc, char **argv) {
  assert(argc == 2);
  struct sockaddr_un endpoint = { .sun_family = AF_UNIX };
  assert(strlen(argv[1]) < sizeof(endpoint.sun_path));
  strcpy(endpoint.sun_path, argv[1]);
  int server = socket(AF_UNIX, SOCK_STREAM | SOCK_CLOEXEC, 0);
  assert(server >= 0 && bind(server, (void *)&endpoint, sizeof(endpoint)) == 0);
  pause_at_wait = 1;
  assert(open_control_socket(&endpoint) == -1 && errno == ETIMEDOUT && attempts == 1);
  assert(fcntl(last_fd, F_GETFD) == -1 && errno == EBADF);
  puts("Deadline crossed in retry wait: ETIMEDOUT, no new attempt, failed fd closed.");
  assert(listen(server, 2) == 0);
  elapsed_pause = pause_at_wait = attempts = 0;
  pause_after_connect = 1;
  assert(open_control_socket(&endpoint) == -1 && errno == ETIMEDOUT && attempts == 1);
  assert(fcntl(last_fd, F_GETFD) == -1 && errno == EBADF);
  puts("Deadline crossed on successful connect: late fd rejected and closed.");
  elapsed_pause = pause_after_connect = 0;
  int fd = open_control_socket(&endpoint);
  assert(fd >= 0 && (fcntl(fd, F_GETFL) & O_NONBLOCK) == 0 && (fcntl(fd, F_GETFD) & FD_CLOEXEC));
  assert(close(fd) == 0 && close(server) == 0 && unlink(argv[1]) == 0);
  puts("On-time success: nonblocking connect, blocking close-on-exec fd for control authentication.");
}
