/* The checked harness includes the connector extracted from the exact approved Tor source. */
#include <jni.h>
#include "tor-connector-deadline.c"
_Static_assert(CONTROL_CONNECT_BUDGET_NS == 150000000LL, "Unexpected connector deadline");

JNIEXPORT jint JNICALL
Java_uk_co_traynor_privategallery_core_browser_hidden_Arm64TorSecurityTest_nativeDeadlines(
    JNIEnv *env, jobject self, jstring endpoint) {
    (void)self;
    const char *path = (*env)->GetStringUTFChars(env, endpoint, NULL);
    if (path == NULL) return -1;
    char *args[] = {"arm64-deadline", (char *)path, NULL};
    int status = main(2, args);
    (*env)->ReleaseStringUTFChars(env, endpoint, path);
    return status;
}
