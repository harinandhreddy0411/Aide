package com.aide.app;

import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;

public abstract class BaseActivity extends AppCompatActivity {

    private int shownTheme;

    @Override
    protected void onCreate(Bundle b) {
        shownTheme = Prefs.theme(this);
        getDelegate().setLocalNightMode(Aide.nightMode(shownTheme));
        super.onCreate(b);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (Prefs.theme(this) != shownTheme) recreate();
    }
}
