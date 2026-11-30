package org.example.demo;

import android.app.Activity;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.widget.TextView;

public final class DemoActivity extends Activity {
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        SharedPreferences preferences = getSharedPreferences("demo", MODE_PRIVATE);
        int launch = preferences.getInt("launch", 0) + 1;
        preferences.edit().putInt("launch", launch).apply();
        TextView view = new TextView(this);
        int prefix = getResources().getIdentifier("launch_prefix", "string", getPackageName());
        view.setText(getString(prefix) + " " + launch + " | " + getPackageName());
        setContentView(view);
    }
}
