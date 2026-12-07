package com.example.albertup.ui;

import android.content.Context;
import android.database.sqlite.SQLiteException;
import android.view.View;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.albertup.R;
import com.example.albertup.data.WorkoutRepository;
import com.example.albertup.model.WorkoutSet;
import com.example.albertup.ui.util.Formats;
import com.google.android.material.snackbar.Snackbar;

/** Confirms set changes and preserves Undo for a creation or deletion. */
public final class SetFeedback {

    private SetFeedback() {
    }

    public static void show(@NonNull View root, @Nullable View anchor,
                            @NonNull LoggedSetResult result,
                            @NonNull WorkoutRepository repository) {
        Context context = root.getContext();
        if (!result.getOwner().equals(repository.getOwner())) {
            return;
        }
        WorkoutSet set = result.getSet();
        String what = Formats.exerciseCount(context, set.getExercise(), set.getReps());
        String message;
        Snackbar snackbar;
        switch (result.getAction()) {
            case CREATED:
                message = context.getString(result.isNewRecord()
                        ? R.string.feedback_new_record : R.string.feedback_set_created, what);
                snackbar = Snackbar.make(root, message, Snackbar.LENGTH_LONG)
                        .setAction(R.string.action_undo, v -> undo(context, result, repository));
                break;
            case UPDATED:
                message = context.getString(R.string.feedback_set_updated, what);
                snackbar = Snackbar.make(root, message, Snackbar.LENGTH_SHORT);
                break;
            case DELETED:
            default:
                message = context.getString(R.string.feedback_set_deleted, what);
                snackbar = Snackbar.make(root, message, Snackbar.LENGTH_LONG)
                        .setAction(R.string.action_undo, v -> undo(context, result, repository));
                break;
        }
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show();
        if (anchor != null && anchor.getVisibility() == View.VISIBLE) {
            snackbar.setAnchorView(anchor);
        }
        snackbar.show();
    }

    private static void undo(Context context, LoggedSetResult result, WorkoutRepository repository) {
        if (!result.getOwner().equals(repository.getOwner())) {
            Toast.makeText(context, R.string.error_account_changed, Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            if (result.getAction() == LoggedSetResult.Action.DELETED) {
                repository.restoreSet(result.getSet());
            } else if (!repository.deleteSet(result.getSet().getId())) {
                Toast.makeText(context, R.string.error_set_not_found, Toast.LENGTH_SHORT).show();
                return;
            }
            Toast.makeText(context, R.string.feedback_set_undone, Toast.LENGTH_SHORT).show();
        } catch (SQLiteException e) {
            Toast.makeText(context, R.string.error_set_storage, Toast.LENGTH_SHORT).show();
        }
    }
}
