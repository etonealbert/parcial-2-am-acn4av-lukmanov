package com.example.albertup;

import android.app.Application;
import android.content.Context;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.content.ContextCompat;

import com.example.albertup.cloud.CloudSync;
import com.example.albertup.data.AppSettings;
import com.example.albertup.data.WorkoutRepository;

/** Applies the saved theme and keeps cloud synchronization alive across screens. */
public class AlberTupApplication extends Application {

    private CloudSync cloudSync;

    @Override
    public void onCreate() {
        super.onCreate();
        AppCompatDelegate.setDefaultNightMode(new AppSettings(this).getNightMode());
        cloudSync = new CloudSync(this, WorkoutRepository.getInstance(this));
        cloudSync.addListener(this::showSyncFeedback);
    }

    @NonNull
    public static CloudSync cloud(@NonNull Context context) {
        return ((AlberTupApplication) context.getApplicationContext()).cloudSync;
    }

    private void showSyncFeedback() {
        CloudSync.Status status = cloudSync.getStatus();
        switch (status) {
            case SYNCED:
            case PENDING:
            case FAILED:
            case DENIED:
                Toast.makeText(ContextCompat.getContextForLanguage(this), status.message,
                        Toast.LENGTH_SHORT).show();
                break;
            default:
                break;
        }
    }
}
