package com.example.albertup.data;

import static com.example.albertup.data.WorkoutDbHelper.COL_DELETED;
import static com.example.albertup.data.WorkoutDbHelper.COL_EXERCISE;
import static com.example.albertup.data.WorkoutDbHelper.COL_GOAL;
import static com.example.albertup.data.WorkoutDbHelper.COL_ID;
import static com.example.albertup.data.WorkoutDbHelper.COL_OWNER;
import static com.example.albertup.data.WorkoutDbHelper.COL_PERFORMED_AT;
import static com.example.albertup.data.WorkoutDbHelper.COL_REPS;
import static com.example.albertup.data.WorkoutDbHelper.COL_REVISION;
import static com.example.albertup.data.WorkoutDbHelper.COL_UPDATED_AT;
import static com.example.albertup.data.WorkoutDbHelper.COL_UUID;
import static com.example.albertup.data.WorkoutDbHelper.TABLE_PROFILES;
import static com.example.albertup.data.WorkoutDbHelper.TABLE_SETS;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.DatabaseUtils;
import android.database.sqlite.SQLiteDatabase;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.albertup.model.Exercise;
import com.example.albertup.model.WorkoutSet;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** SQLite is the source for the UI. Local mutations and pending revisions share the same rows. */
@MainThread
public final class WorkoutRepository {

    private static final String OWNER = COL_OWNER + " = ?";
    private static final String VISIBLE = OWNER + " AND " + COL_DELETED + " = 0";
    private static final String BY_ID = VISIBLE + " AND " + COL_ID + " = ?";
    private static final String BY_UUID = OWNER + " AND " + COL_UUID + " = ?";
    private static final String PENDING = OWNER + " AND " + COL_REVISION + " > 0";
    private static final String[] SET_COLUMNS = {COL_ID, COL_UUID, COL_EXERCISE, COL_REPS,
            COL_PERFORMED_AT, COL_UPDATED_AT, COL_REVISION, COL_DELETED};

    private static WorkoutRepository instance;

    private final WorkoutDbHelper dbHelper;
    private final AppSettings settings;
    private final Set<Runnable> listeners = new LinkedHashSet<>();
    private String owner = "";

    private WorkoutRepository(Context context) {
        dbHelper = new WorkoutDbHelper(context);
        settings = new AppSettings(context);
    }

    @NonNull
    public static WorkoutRepository getInstance(@NonNull Context context) {
        if (instance == null) {
            instance = new WorkoutRepository(context);
        }
        return instance;
    }

    @NonNull
    public String getOwner() {
        return owner;
    }

    public void setOwner(@Nullable String uid) {
        String next = uid == null ? "" : uid;
        if (!owner.equals(next)) {
            owner = next;
            notifyChanged();
        }
    }

    public void addListener(@NonNull Runnable listener) {
        listeners.add(listener);
    }

    public void removeListener(@NonNull Runnable listener) {
        listeners.remove(listener);
    }

    private void notifyChanged() {
        for (Runnable listener : new ArrayList<>(listeners)) {
            listener.run();
        }
    }

    @NonNull
    public WorkoutSet addSet(@NonNull Exercise exercise, int reps, long performedAt) {
        WorkoutSet set = new WorkoutSet(-1, UUID.randomUUID().toString(), exercise, reps,
                performedAt, System.currentTimeMillis());
        ContentValues values = setValues(set);
        values.put(COL_OWNER, owner);
        values.put(COL_UUID, set.getUuid());
        values.put(COL_REVISION, owner.isEmpty() ? 0 : 1);
        long id = writable().insertOrThrow(TABLE_SETS, null, values);
        notifyChanged();
        return new WorkoutSet(id, set.getUuid(), exercise, reps, performedAt, set.getUpdatedAt());
    }

    /** Used by Undo. A queued cloud deletion is replaced by a newer write for the same UUID. */
    public void restoreSet(@NonNull WorkoutSet set) {
        WorkoutSet restored = new WorkoutSet(set.getId(), set.getUuid(), set.getExercise(),
                set.getReps(), set.getPerformedAt(), System.currentTimeMillis());
        ContentValues values = setValues(restored);
        values.put(COL_DELETED, 0);
        SQLiteDatabase db = writable();
        db.beginTransaction();
        try {
            String[] args = {owner, set.getUuid()};
            if (db.update(TABLE_SETS, values, BY_UUID, args) > 0) {
                markSetPending(db, BY_UUID, args);
            } else {
                values.put(COL_ID, set.getId());
                values.put(COL_OWNER, owner);
                values.put(COL_UUID, set.getUuid());
                values.put(COL_REVISION, owner.isEmpty() ? 0 : 1);
                db.insertOrThrow(TABLE_SETS, null, values);
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        notifyChanged();
    }

    public boolean updateSet(long id, @NonNull Exercise exercise, int reps) {
        ContentValues values = new ContentValues();
        values.put(COL_EXERCISE, exercise.getId());
        values.put(COL_REPS, reps);
        values.put(COL_UPDATED_AT, System.currentTimeMillis());
        return mutateSet(id, values);
    }

    public boolean deleteSet(long id) {
        if (!owner.isEmpty()) {
            ContentValues values = new ContentValues();
            values.put(COL_DELETED, 1);
            return mutateSet(id, values);
        }
        boolean changed = writable().delete(TABLE_SETS, BY_ID, argsForId(id)) > 0;
        if (changed) {
            notifyChanged();
        }
        return changed;
    }

    private boolean mutateSet(long id, ContentValues values) {
        SQLiteDatabase db = writable();
        boolean changed;
        db.beginTransaction();
        try {
            String[] args = argsForId(id);
            // Mark before updating, since the visible-row predicate excludes deleted rows.
            markSetPending(db, BY_ID, args);
            changed = db.update(TABLE_SETS, values, BY_ID, args) > 0;
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        if (changed) {
            notifyChanged();
        }
        return changed;
    }

    private void markSetPending(SQLiteDatabase db, String where, String[] args) {
        if (!owner.isEmpty()) {
            db.execSQL("UPDATE " + TABLE_SETS + " SET " + COL_REVISION + " = "
                    + COL_REVISION + " + 1 WHERE " + where, args);
        }
    }

    public boolean hasGuestSets() {
        return DatabaseUtils.longForQuery(readable(),
                "SELECT EXISTS(SELECT 1 FROM " + TABLE_SETS + " WHERE " + VISIBLE + ")",
                new String[]{""}) != 0;
    }

    /** Moves guest rows into the active account, retaining any account row with the same UUID. */
    public void importGuestSets() {
        if (owner.isEmpty()) {
            return;
        }
        SQLiteDatabase db = writable();
        db.beginTransaction();
        try {
            db.execSQL("UPDATE " + TABLE_SETS + " SET " + COL_OWNER + " = ?, "
                    + COL_REVISION + " = 1 WHERE " + OWNER + " AND " + COL_UUID
                    + " NOT IN (SELECT " + COL_UUID + " FROM " + TABLE_SETS + " WHERE " + OWNER + ")",
                    new String[]{owner, "", owner});
            db.delete(TABLE_SETS, OWNER, new String[]{""});
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        notifyChanged();
    }

    public int getDailyGoal() {
        Profile profile = owner.isEmpty() ? null : getProfile(owner);
        return profile == null ? settings.getDailyGoal() : profile.goal;
    }

    public void setDailyGoal(int value) {
        int goal = AppSettings.clampGoal(value);
        if (owner.isEmpty()) {
            settings.setDailyGoal(goal);
        } else {
            Profile profile = getProfile(owner);
            writeProfile(owner, goal, profile == null ? 1 : profile.revision + 1);
        }
        notifyChanged();
    }

    @Nullable
    public Profile getProfile(@NonNull String uid) {
        try (Cursor cursor = readable().query(TABLE_PROFILES, new String[]{COL_GOAL, COL_REVISION},
                OWNER, new String[]{uid}, null, null, null)) {
            return cursor.moveToFirst() ? new Profile(cursor.getInt(0), cursor.getLong(1)) : null;
        }
    }

    /** Applies a server read, or schedules creation of a profile if the goal is missing. */
    public void applyRemoteGoal(@NonNull String uid, @Nullable Integer goal) {
        Profile local = getProfile(uid);
        if (local != null && local.revision != 0) {
            return;
        }
        if (goal == null) {
            writeProfile(uid, local == null ? settings.getDailyGoal() : local.goal, 1);
            notifyChanged();
        } else if (local == null || local.goal != goal) {
            writeProfile(uid, goal, 0);
            notifyChanged();
        }
    }

    private void writeProfile(String uid, int goal, long revision) {
        ContentValues values = new ContentValues();
        values.put(COL_OWNER, uid);
        values.put(COL_GOAL, goal);
        values.put(COL_REVISION, revision);
        writable().replaceOrThrow(TABLE_PROFILES, null, values);
    }

    @NonNull
    public List<PendingSet> getPendingSets(@NonNull String uid, int limit) {
        List<PendingSet> sets = new ArrayList<>();
        try (Cursor cursor = readable().query(TABLE_SETS, SET_COLUMNS, PENDING,
                new String[]{uid}, null, null, COL_ID, Integer.toString(limit))) {
            while (cursor.moveToNext()) {
                WorkoutSet set = readSet(cursor);
                if (set != null) {
                    sets.add(new PendingSet(set, cursor.getLong(6), cursor.getInt(7) != 0));
                }
            }
        }
        return sets;
    }

    /** Clears only the exact revisions acknowledged by Firestore. */
    public void acknowledge(@NonNull String uid, @NonNull List<PendingSet> sets,
                            @Nullable Profile profile) {
        SQLiteDatabase db = writable();
        ContentValues clean = new ContentValues();
        clean.put(COL_REVISION, 0);
        db.beginTransaction();
        try {
            for (PendingSet pending : sets) {
                String where = BY_UUID + " AND " + COL_REVISION + " = ?";
                String[] args = {uid, pending.set.getUuid(), Long.toString(pending.revision)};
                if (pending.deleted) {
                    db.delete(TABLE_SETS, where, args);
                } else {
                    db.update(TABLE_SETS, clean, where, args);
                }
            }
            if (profile != null) {
                db.update(TABLE_PROFILES, clean, OWNER + " AND " + COL_REVISION + " = ?",
                        new String[]{uid, Long.toString(profile.revision)});
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    /** Reconciles a complete server snapshot. Pending local rows are retained until acknowledged. */
    public void applyRemoteSets(@NonNull String uid, @NonNull Map<String, WorkoutSet> remote) {
        SQLiteDatabase db = writable();
        boolean changed;
        db.beginTransaction();
        try {
            Set<String> existing = new LinkedHashSet<>();
            List<String> removed = new ArrayList<>();
            List<WorkoutSet> edited = new ArrayList<>();
            try (Cursor cursor = db.query(TABLE_SETS, SET_COLUMNS, OWNER, new String[]{uid},
                    null, null, null)) {
                while (cursor.moveToNext()) {
                    String uuid = cursor.getString(1);
                    existing.add(uuid);
                    if (cursor.getLong(6) > 0) {
                        continue;
                    }
                    WorkoutSet incoming = remote.get(uuid);
                    if (incoming == null) {
                        removed.add(uuid);
                    } else if (!sameSetContents(cursor, incoming)) {
                        edited.add(incoming);
                    }
                }
            }
            for (String uuid : removed) {
                db.delete(TABLE_SETS, BY_UUID, new String[]{uid, uuid});
            }
            for (WorkoutSet incoming : edited) {
                db.update(TABLE_SETS, setValues(incoming), BY_UUID, new String[]{uid, incoming.getUuid()});
            }
            changed = !removed.isEmpty() || !edited.isEmpty();
            for (WorkoutSet incoming : remote.values()) {
                if (existing.add(incoming.getUuid())) {
                    ContentValues values = setValues(incoming);
                    values.put(COL_OWNER, uid);
                    values.put(COL_UUID, incoming.getUuid());
                    db.insertOrThrow(TABLE_SETS, null, values);
                    changed = true;
                }
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        if (changed) {
            notifyChanged();
        }
    }

    private static boolean sameSetContents(Cursor cursor, WorkoutSet incoming) {
        return incoming.getExercise().getId().equals(cursor.getString(2))
                && incoming.getReps() == cursor.getInt(3)
                && incoming.getPerformedAt() == cursor.getLong(4)
                && incoming.getUpdatedAt() == cursor.getLong(5);
    }

    private static ContentValues setValues(WorkoutSet set) {
        ContentValues values = new ContentValues();
        values.put(COL_EXERCISE, set.getExercise().getId());
        values.put(COL_REPS, set.getReps());
        values.put(COL_PERFORMED_AT, set.getPerformedAt());
        values.put(COL_UPDATED_AT, set.getUpdatedAt());
        return values;
    }

    @Nullable
    public WorkoutSet getSet(long id) {
        try (Cursor cursor = readable().query(TABLE_SETS, SET_COLUMNS, BY_ID, argsForId(id),
                null, null, null)) {
            return cursor.moveToFirst() ? readSet(cursor) : null;
        }
    }

    @NonNull
    public List<WorkoutSet> getSetsBetween(long startInclusive, long endExclusive) {
        try (Cursor cursor = readable().query(TABLE_SETS, SET_COLUMNS,
                VISIBLE + " AND " + COL_PERFORMED_AT + " >= ? AND " + COL_PERFORMED_AT + " < ?",
                new String[]{owner, Long.toString(startInclusive), Long.toString(endExclusive)},
                null, null, COL_PERFORMED_AT + " ASC, " + COL_ID + " ASC")) {
            return readSets(cursor);
        }
    }

    @NonNull
    public List<WorkoutSet> getAllSets(@Nullable Exercise exercise) {
        String selection = exercise == null ? VISIBLE : VISIBLE + " AND " + COL_EXERCISE + " = ?";
        String[] args = exercise == null ? new String[]{owner} : new String[]{owner, exercise.getId()};
        try (Cursor cursor = readable().query(TABLE_SETS, SET_COLUMNS, selection, args,
                null, null, COL_PERFORMED_AT + " DESC, " + COL_ID + " DESC")) {
            return readSets(cursor);
        }
    }

    @NonNull
    public List<Long> getAllPerformedAt() {
        List<Long> timestamps = new ArrayList<>();
        try (Cursor cursor = readable().query(TABLE_SETS, new String[]{COL_PERFORMED_AT},
                VISIBLE, new String[]{owner}, null, null, COL_PERFORMED_AT + " DESC")) {
            while (cursor.moveToNext()) {
                timestamps.add(cursor.getLong(0));
            }
        }
        return timestamps;
    }

    public int getBestReps(@NonNull Exercise exercise) {
        return getBestReps(exercise, -1L);
    }

    /** Best single set for the exercise, ignoring {@code excludedSetId} (pass -1 for none). */
    public int getBestReps(@NonNull Exercise exercise, long excludedSetId) {
        return (int) DatabaseUtils.longForQuery(readable(),
                "SELECT COALESCE(MAX(" + COL_REPS + "), 0) FROM " + TABLE_SETS
                        + " WHERE " + VISIBLE + " AND " + COL_EXERCISE + " = ? AND " + COL_ID + " != ?",
                new String[]{owner, exercise.getId(), Long.toString(excludedSetId)});
    }

    public int getTotalReps(@Nullable Exercise exercise) {
        return (int) aggregate("COALESCE(SUM(" + COL_REPS + "), 0)", exercise);
    }

    public int getSetCount(@Nullable Exercise exercise) {
        return (int) aggregate("COUNT(*)", exercise);
    }

    private long aggregate(String expression, @Nullable Exercise exercise) {
        String sql = "SELECT " + expression + " FROM " + TABLE_SETS + " WHERE " + VISIBLE;
        if (exercise == null) {
            return DatabaseUtils.longForQuery(readable(), sql, new String[]{owner});
        }
        return DatabaseUtils.longForQuery(readable(), sql + " AND " + COL_EXERCISE + " = ?",
                new String[]{owner, exercise.getId()});
    }

    private String[] argsForId(long id) {
        return new String[]{owner, Long.toString(id)};
    }

    private static List<WorkoutSet> readSets(Cursor cursor) {
        List<WorkoutSet> sets = new ArrayList<>(cursor.getCount());
        while (cursor.moveToNext()) {
            WorkoutSet set = readSet(cursor);
            if (set != null) {
                sets.add(set);
            }
        }
        return sets;
    }

    @Nullable
    private static WorkoutSet readSet(Cursor cursor) {
        Exercise exercise = Exercise.fromId(cursor.getString(2));
        return exercise == null ? null : new WorkoutSet(cursor.getLong(0), cursor.getString(1),
                exercise, cursor.getInt(3), cursor.getLong(4), cursor.getLong(5));
    }

    private SQLiteDatabase readable() {
        return dbHelper.getReadableDatabase();
    }

    private SQLiteDatabase writable() {
        return dbHelper.getWritableDatabase();
    }

    public static final class PendingSet {
        public final WorkoutSet set;
        public final long revision;
        public final boolean deleted;

        PendingSet(WorkoutSet set, long revision, boolean deleted) {
            this.set = set;
            this.revision = revision;
            this.deleted = deleted;
        }
    }

    public static final class Profile {
        public final int goal;
        public final long revision;

        Profile(int goal, long revision) {
            this.goal = goal;
            this.revision = revision;
        }
    }
}
