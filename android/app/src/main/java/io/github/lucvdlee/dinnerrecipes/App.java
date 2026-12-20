package io.github.lucvdlee.dinnerrecipes;

import android.app.Application;
import android.util.Log;

import java.io.PrintWriter;
import java.io.StringWriter;

/** Saves the last crash so the next launch can show it on screen instead of failing silently. */
public class App extends Application {
    static final String PREFS = "startup";
    static final String LAST_CRASH = "lastCrash";

    @Override
    public void onCreate() {
        super.onCreate();
        final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            try {
                StringWriter trace = new StringWriter();
                error.printStackTrace(new PrintWriter(trace));
                getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                        .putString(LAST_CRASH, trace.toString()).commit();
            } catch (Throwable ignored) {
                Log.e("DinnerRecipes", "Could not save crash", ignored);
            }
            if (previous != null) previous.uncaughtException(thread, error);
        });
    }
}
