package com.example.albertup.data;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

/** Account-scoped SQLite history and its durable pending writes. */
final class WorkoutDbHelper extends SQLiteOpenHelper {

    private static final String DATABASE_NAME = "albertup.db";
    private static final int DATABASE_VERSION = 2;

    static final String TABLE_SETS = "workout_sets";
    static final String TABLE_PROFILES = "workout_profiles";
    static final String COL_ID = "_id";
    static final String COL_OWNER = "owner";
    static final String COL_UUID = "uuid";
    static final String COL_EXERCISE = "exercise_id";
    static final String COL_REPS = "reps";
    static final String COL_PERFORMED_AT = "performed_at";
    static final String COL_UPDATED_AT = "updated_at";
    static final String COL_REVISION = "pending_revision";
    static final String COL_DELETED = "deleted";
    static final String COL_GOAL = "daily_goal";

    WorkoutDbHelper(Context context) {
        super(context.getApplicationContext(), DATABASE_NAME, null, DATABASE_VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE " + TABLE_SETS + " ("
                + COL_ID + " INTEGER PRIMARY KEY AUTOINCREMENT, "
                + COL_OWNER + " TEXT NOT NULL DEFAULT '', "
                + COL_UUID + " TEXT NOT NULL, "
                + COL_EXERCISE + " TEXT NOT NULL, "
                + COL_REPS + " INTEGER NOT NULL CHECK (" + COL_REPS + " > 0), "
                + COL_PERFORMED_AT + " INTEGER NOT NULL, "
                + COL_UPDATED_AT + " INTEGER NOT NULL, "
                + COL_REVISION + " INTEGER NOT NULL DEFAULT 0, "
                + COL_DELETED + " INTEGER NOT NULL DEFAULT 0, "
                + "UNIQUE (" + COL_OWNER + ", " + COL_UUID + "))");
        db.execSQL("CREATE INDEX idx_owner_performed_at ON " + TABLE_SETS
                + " (" + COL_OWNER + ", " + COL_PERFORMED_AT + ")");
        db.execSQL("CREATE INDEX idx_owner_exercise ON " + TABLE_SETS
                + " (" + COL_OWNER + ", " + COL_EXERCISE + ", " + COL_REPS + ")");
        db.execSQL("CREATE TABLE " + TABLE_PROFILES + " ("
                + COL_OWNER + " TEXT PRIMARY KEY NOT NULL, "
                + COL_GOAL + " INTEGER NOT NULL, "
                + COL_REVISION + " INTEGER NOT NULL DEFAULT 0)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion == 1) {
            db.execSQL("ALTER TABLE " + TABLE_SETS + " RENAME TO workout_sets_v1");
            onCreate(db);
            String legacyColumns = COL_ID + ", " + COL_UUID + ", " + COL_EXERCISE + ", "
                    + COL_REPS + ", " + COL_PERFORMED_AT + ", " + COL_UPDATED_AT;
            db.execSQL("INSERT INTO " + TABLE_SETS + " (" + legacyColumns + ") "
                    + "SELECT " + legacyColumns + " FROM workout_sets_v1");
            db.execSQL("DROP TABLE workout_sets_v1");
        }
    }
}
