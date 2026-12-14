package com.livemonitor.app;

import android.content.Context;

import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.regex.Pattern;

/** Sanitized crash and settings-exception logging. */
final class CrashLogger {
    private static final Pattern COOKIE_HEADER = Pattern.compile("(?im)(\\b(?:cookie|set-cookie)\\s*[:=]\\s*)[^\\r\\n]*");
    private static final Pattern AUTH_HEADER = Pattern.compile("(?i)(\\b(?:authorization|proxy-authorization)\\s*[:=]\\s*)(?:bearer\\s+)?[^\\s,;]+(?:\\s+[^\\s,;]+)?");
    private static final Pattern BEARER = Pattern.compile("(?i)\\bbearer\\s+[A-Za-z0-9._~+/=-]+");
    private static final Pattern SECRET_KEY = Pattern.compile("(?i)(\\b[\\w.-]*(?:token|secret|password|cookie|api[_-]?key)[\\w.-]*\\s*[:=]\\s*)(?:\"[^\"]*\"|'[^']*'|[^\\s,;&]+)");
    private static final Pattern COOKIE_PAIR = Pattern.compile("(?i)\\b(?:__Secure-[A-Za-z0-9_-]+|SID(?:CC|TS|C)?|HSID|SSID|APISID|SAPISID|LOGIN_INFO|VISITOR_INFO1_LIVE|YSC|PREF|__Secure-1PSID(?:TS|CC)?)\\s*=\\s*[^;\\s,]+" );
    private static final Pattern JWT = Pattern.compile("\\beyJ[A-Za-z0-9_-]{10,}\\.[A-Za-z0-9_-]{10,}\\.[A-Za-z0-9_-]{5,}\\b");

    private CrashLogger() {}

    static void writeCrash(Context context, Thread thread, Throwable error) {
        String report = reportText(thread, error);
        try {
            File directory = context.getExternalFilesDir(null);
            if (directory != null) {
                if (!directory.exists()) directory.mkdirs();
                try (FileOutputStream output = new FileOutputStream(new File(directory, "crash_last.txt"), false)) {
                    output.write(report.getBytes(StandardCharsets.UTF_8));
                    output.flush();
                }
            }
        } catch (Throwable ignored) {
            // Continue with the structured App Log even if external storage is unavailable.
        }
        appendToAppLog(context, "Uncaught exception on " + (thread == null ? "unknown thread" : thread.getName()), report);
    }

    static void logHandledException(Context context, String operation, Throwable error) {
        appendToAppLog(context, "Settings error while " + operation, reportText(Thread.currentThread(), error));
    }

    static String safeMessage(Throwable error) {
        String message = error == null ? "Unknown error" : error.getMessage();
        if (message == null || message.trim().isEmpty()) message = error == null ? "Unknown error" : error.getClass().getSimpleName();
        message = redact(message).replace('\n', ' ').replace('\r', ' ').trim();
        return message.length() > 120 ? message.substring(0, 117) + "..." : message;
    }

    private static String reportText(Thread thread, Throwable error) {
        StringWriter buffer = new StringWriter();
        if (error != null) error.printStackTrace(new PrintWriter(buffer));
        String message = error == null || error.getMessage() == null ? "" : error.getMessage();
        return redact("Exception: " + (error == null ? "Unknown" : error.getClass().getName())
            + "\nMessage: " + message
            + "\nThread: " + (thread == null ? "unknown" : thread.getName())
            + "\nStack trace:\n" + buffer);
    }

    private static String redact(String value) {
        if (value == null) return "";
        String result = COOKIE_HEADER.matcher(value).replaceAll("$1<redacted>");
        result = AUTH_HEADER.matcher(result).replaceAll("$1<redacted>");
        result = BEARER.matcher(result).replaceAll("Bearer <redacted>");
        result = SECRET_KEY.matcher(result).replaceAll("$1<redacted>");
        result = COOKIE_PAIR.matcher(result).replaceAll("<redacted-cookie>");
        return JWT.matcher(result).replaceAll("<redacted-token>");
    }

    private static void appendToAppLog(Context context, String message, String details) {
        try {
            AppStorage storage = new AppStorage(context.getApplicationContext());
            List<LogItem> logs = storage.loadLogs();
            LogItem entry = LogItem.error(LogItem.SOURCE_APP, message, details);
            entry.setCopyable(false);
            logs.add(entry);
            storage.saveLogs(logs);
        } catch (Throwable ignored) {
            // Best-effort logging only; never recurse through the uncaught handler.
        }
    }
}
