package com.aide.app;

import android.app.Application;

import androidx.appcompat.app.AppCompatDelegate;

public class Aide extends Application {

    @Override
    public void onCreate() {
        super.onCreate();
        AppCompatDelegate.setDefaultNightMode(nightMode(Prefs.theme(this)));
    }

    static int nightMode(int pref) {
        return pref == 1 ? AppCompatDelegate.MODE_NIGHT_NO
                : pref == 2 ? AppCompatDelegate.MODE_NIGHT_YES : AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM;
    }
}
