// The client's log lines into Apple's unified log (Console.app, idevicesyslog,
// sysdiagnose). os_log_with_type is a macro over a constant format string, so it
// cannot be called from Kotlin/Native directly, and NSLog's varargs crash there:
// this one function is the bridge. Every line is %{public}s, or the unified log
// would redact it as <private> on a device.
#ifndef CIRIS_OSLOG_H
#define CIRIS_OSLOG_H

#include <os/log.h>
#include <stdint.h>

#define CIRIS_OSLOG_DEBUG 0
#define CIRIS_OSLOG_INFO 1
#define CIRIS_OSLOG_DEFAULT 2
#define CIRIS_OSLOG_ERROR 3

static inline void ciris_os_log(uint8_t level, const char *msg) {
    // One log object for the client, made once: subsystem ai.ciris.mobile,
    // category "client"; the tag is in the message, as it is in every other log.
    static os_log_t log = NULL;
    if (log == NULL) log = os_log_create("ai.ciris.mobile", "client");
    os_log_type_t type;
    switch (level) {
        case CIRIS_OSLOG_DEBUG: type = OS_LOG_TYPE_DEBUG; break;
        case CIRIS_OSLOG_INFO: type = OS_LOG_TYPE_INFO; break;
        case CIRIS_OSLOG_ERROR: type = OS_LOG_TYPE_ERROR; break;
        default: type = OS_LOG_TYPE_DEFAULT; break;
    }
    os_log_with_type(log, type, "%{public}s", msg);
}

#endif
