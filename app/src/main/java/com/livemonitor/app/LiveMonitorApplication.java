package com.livemonitor.app;

import android.app.Application;
import android.content.Context;

/** Installs a last-chance crash reporter for uncaught app exceptions. */
public final class LiveMonitorApplication extends Application {
    @Override public void onCreate() {
        super.onCreate();
        final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            try {
                CrashLogger.writeCrash(getApplicationContext(), thread, error);
            } catch (Throwable ignored) {
                // Crash reporting must never prevent Android's previous handler from running.
            }
            if (previous != null) previous.uncaughtException(thread, error);
        });
    }
}
