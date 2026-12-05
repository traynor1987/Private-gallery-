/* Runner-local regression for the proposed control connector. It serves no
 * protocol bytes. Android process isolation and onion traffic have separate receipts. */
#include <dirent.h>
#include <errno.h>
#include <poll.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/socket.h>
#include <sys/stat.h>
#include <sys/un.h>
#include <unistd.h>

#define REQUIRE(c) do { if (!(c)) { fprintf(stderr, "check failed at line %d: %s\n", __LINE__, #c); exit(1); } } while (0)

static int listener;
static unsigned waits;
static int enable_after_refusal;

/* A barrier at the retry delay makes bind-before-listen deterministic.
 * connect(), close(), poll(), listen() and peer credentials all use the kernel. */
static int barrier_poll(struct pollfd *fds, nfds_t count, int delay) {
  ++waits;
  if (enable_after_refusal && waits == 1)
    REQUIRE(listen(listener, 1) == 0);
  return poll(fds, count, delay);
}

#define poll barrier_poll
#include "control_connector.inc"
#undef poll

static int open_fd_count(void) {
  DIR *directory = opendir("/proc/self/fd");
  REQUIRE(directory != NULL);
  int entries = 0;
  while (readdir(directory) != NULL) ++entries;
  REQUIRE(closedir(directory) == 0);
  return entries;
}

int main(int argc, char **argv) {
  REQUIRE(argc == 2);
  struct sockaddr_un addr = { .sun_family = AF_UNIX };
  REQUIRE(strlen(argv[1]) < sizeof(addr.sun_path));
  strcpy(addr.sun_path, argv[1]);
  int initial_fds = open_fd_count();
  REQUIRE(open_control_socket(&addr) == -1 && errno == ENOENT && waits == 0);
  listener = socket(AF_UNIX, SOCK_STREAM | SOCK_CLOEXEC, 0);
  REQUIRE(listener >= 0);
  REQUIRE(bind(listener, (struct sockaddr *)&addr, sizeof(addr)) == 0);
  struct stat bound, listening;
  REQUIRE(lstat(addr.sun_path, &bound) == 0 && S_ISSOCK(bound.st_mode) && bound.st_uid == getuid());
  REQUIRE(open_control_socket(&addr) == -1 && errno == ECONNREFUSED && waits == 10);
  REQUIRE(open_fd_count() == initial_fds + 1);
  puts("Permanent refusal: 11 real attempts, final ECONNREFUSED, descriptors retired.");

  waits = 0;
  enable_after_refusal = 1;
  int client = open_control_socket(&addr);
  REQUIRE(client >= 0 && waits == 1);
  REQUIRE(lstat(addr.sun_path, &listening) == 0 && bound.st_ino == listening.st_ino);
  struct ucred peer;
  socklen_t size = sizeof(peer);
  REQUIRE(getsockopt(client, SOL_SOCKET, SO_PEERCRED, &peer, &size) == 0);
  REQUIRE(peer.pid == getpid() && peer.uid == getuid());
  REQUIRE(close(client) == 0 && close(listener) == 0 && unlink(addr.sun_path) == 0);
  REQUIRE(open_fd_count() == initial_fds);
  puts("Transient refusal: connected after listen on the same private inode; peer PID/UID verified.");
  return 0;
}
