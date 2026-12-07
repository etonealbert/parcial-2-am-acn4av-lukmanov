package com.example.albertup.cloud;

import android.content.Context;
import android.database.sqlite.SQLiteException;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.example.albertup.R;
import com.example.albertup.data.AppSettings;
import com.example.albertup.model.Exercise;
import com.example.albertup.data.WorkoutRepository;
import com.example.albertup.data.WorkoutRepository.PendingSet;
import com.example.albertup.data.WorkoutRepository.Profile;
import com.example.albertup.model.WorkoutSet;
import com.example.albertup.domain.RepsPolicy;
import com.google.firebase.FirebaseApp;
import com.google.firebase.Timestamp;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreException;
import com.google.firebase.firestore.FirebaseFirestoreSettings;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.MemoryCacheSettings;
import com.google.firebase.firestore.MetadataChanges;
import com.google.firebase.firestore.SetOptions;
import com.google.firebase.firestore.SnapshotMetadata;
import com.google.firebase.firestore.WriteBatch;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Connects an authenticated user's SQLite history and daily goal to Firestore. */
@MainThread
public final class CloudSync {

    public enum Status {
        UNCONFIGURED(R.string.settings_account_not_configured),
        SIGNED_OUT(R.string.settings_account_signed_out),
        SYNCING(R.string.sync_in_progress),
        PENDING(R.string.sync_pending),
        SYNCED(R.string.sync_complete),
        FAILED(R.string.sync_failed),
        DENIED(R.string.sync_denied);

        @StringRes public final int message;

        Status(@StringRes int message) {
            this.message = message;
        }
    }

    private static final String TAG = "CloudSync";
    private static final long PENDING_TIMEOUT_MS = 12_000L;
    private static final int SETS_PER_BATCH = 100;
    private static final String FIELD_GOAL = "dailyGoal";
    private static final String FIELD_EXERCISE = "exerciseId";
    private static final String FIELD_REPS = "reps";
    private static final String FIELD_PERFORMED_AT = "performedAt";
    private static final String FIELD_UPDATED_AT = "updatedAt";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable pendingTimeout = () -> publish(Status.PENDING);
    private final Set<String> writing = new HashSet<>();
    private final Set<Runnable> listeners = new LinkedHashSet<>();
    private final WorkoutRepository repository;
    @Nullable private final FirebaseAuth auth;
    @Nullable private final FirebaseFirestore firestore;
    @Nullable private Session session;
    private Status status;

    public CloudSync(@NonNull Context context, @NonNull WorkoutRepository repository) {
        this.repository = repository;
        FirebaseApp app = FirebaseApp.getApps(context).stream()
                .filter(candidate -> FirebaseApp.DEFAULT_APP_NAME.equals(candidate.getName()))
                .findFirst().orElse(null);
        if (app == null) {
            auth = null;
            firestore = null;
            status = Status.UNCONFIGURED;
            return;
        }
        auth = FirebaseAuth.getInstance(app);
        firestore = FirebaseFirestore.getInstance(app);
        // SQLite owns durable history and queued writes. Do not replay a second disk queue.
        firestore.setFirestoreSettings(new FirebaseFirestoreSettings.Builder()
                .setLocalCacheSettings(MemoryCacheSettings.newBuilder().build())
                .build());
        status = Status.SIGNED_OUT;
        repository.addListener(this::pump);
        onAuthChanged(auth);
        auth.addAuthStateListener(this::onAuthChanged);
    }

    @Nullable
    public FirebaseAuth getAuth() {
        return auth;
    }

    @Nullable
    public FirebaseUser getUser() {
        return auth == null ? null : auth.getCurrentUser();
    }

    @NonNull
    public Status getStatus() {
        return status;
    }

    public void addListener(@NonNull Runnable listener) {
        listeners.add(listener);
    }

    public void removeListener(@NonNull Runnable listener) {
        listeners.remove(listener);
    }

    public void retry() {
        Session active = session;
        if (isActive(active)) {
            beginWaiting();
            listen(active);
            pump();
        }
    }

    private void onAuthChanged(FirebaseAuth auth) {
        FirebaseUser user = auth.getCurrentUser();
        String uid = user == null ? null : user.getUid();
        if (Objects.equals(uid, session == null ? null : session.uid)) {
            return;
        }
        if (session != null) {
            session.stopListening();
        }
        session = null;
        repository.setOwner(uid);
        if (uid == null) {
            publish(Status.SIGNED_OUT);
        } else {
            session = new Session(uid, firestore.collection("users").document(uid));
            beginWaiting();
            listen(session);
            pump();
        }
    }

    private void listen(Session active) {
        active.stopListening();
        int generation = active.generation;
        active.profileListener = active.document.addSnapshotListener(MetadataChanges.INCLUDE,
                (snapshot, error) -> {
                    if (!isCurrentRead(active, generation)) {
                        return;
                    }
                    if (error != null) {
                        fail(active, error);
                    } else if (snapshot != null) {
                        active.profileReady = isServerSnapshot(snapshot.getMetadata());
                        if (active.profileReady) {
                            Long goal = readLong(snapshot, FIELD_GOAL);
                            boolean valid = goal != null && goal >= AppSettings.MIN_DAILY_GOAL
                                    && goal <= AppSettings.MAX_DAILY_GOAL;
                            try {
                                repository.applyRemoteGoal(active.uid, valid ? goal.intValue() : null);
                            } catch (SQLiteException e) {
                                fail(active, e);
                                return;
                            }
                        }
                        pump();
                    }
                });
        active.setsListener = active.document.collection("sets")
                .addSnapshotListener(MetadataChanges.INCLUDE, (snapshot, error) -> {
                    if (!isCurrentRead(active, generation)) {
                        return;
                    }
                    if (error != null) {
                        fail(active, error);
                    } else if (snapshot != null) {
                        active.setsReady = isServerSnapshot(snapshot.getMetadata());
                        if (active.setsReady) {
                            Map<String, WorkoutSet> sets = new HashMap<>();
                            for (DocumentSnapshot document : snapshot.getDocuments()) {
                                WorkoutSet set = readSet(document);
                                if (set != null) {
                                    sets.put(set.getUuid(), set);
                                }
                            }
                            try {
                                repository.applyRemoteSets(active.uid, sets);
                            } catch (SQLiteException e) {
                                fail(active, e);
                                return;
                            }
                        }
                        pump();
                    }
                });
    }

    private void pump() {
        Session active = session;
        if (!isActive(active) || status == Status.FAILED || status == Status.DENIED
                || writing.contains(active.uid)) {
            return;
        }

        List<PendingSet> sets;
        Profile stored;
        try {
            sets = repository.getPendingSets(active.uid, SETS_PER_BATCH);
            stored = repository.getProfile(active.uid);
        } catch (SQLiteException e) {
            fail(active, e);
            return;
        }
        Profile profile = stored != null && stored.revision > 0 ? stored : null;
        if (sets.isEmpty() && profile == null) {
            if (active.refreshAfterWrite) {
                active.refreshAfterWrite = false;
                listen(active);
            }
            if (active.profileReady && active.setsReady) {
                publish(Status.SYNCED);
            } else {
                setWaiting();
            }
            return;
        }

        WriteBatch batch = firestore.batch();
        for (PendingSet pending : sets) {
            DocumentReference ref = active.document.collection("sets").document(pending.set.getUuid());
            if (pending.deleted) {
                batch.delete(ref);
            } else {
                // set() creates or replaces the same document, so retry and Undo are idempotent.
                batch.set(ref, encodeSet(pending.set));
            }
        }
        if (profile != null) {
            batch.set(active.document, Collections.singletonMap(FIELD_GOAL, profile.goal),
                    SetOptions.merge());
        }
        writing.add(active.uid);
        setWaiting();
        batch.commit().addOnCompleteListener(result -> {
            writing.remove(active.uid);
            Session current = session;
            boolean sameUser = isActive(current) && active.uid.equals(current.uid);
            if (result.isSuccessful()) {
                try {
                    repository.acknowledge(active.uid, sets, profile);
                } catch (SQLiteException e) {
                    if (sameUser) {
                        fail(current, e);
                    }
                    return;
                }
                if (sameUser) {
                    // A server event may arrive before the Task completes. Re-read once the
                    // queue drains so events skipped while the row was dirty are reconciled.
                    current.refreshAfterWrite = true;
                    pump();
                }
            } else if (sameUser) {
                fail(current, result.getException());
            }
        });
    }

    private boolean isCurrentRead(Session candidate, int generation) {
        return isActive(candidate) && candidate.generation == generation;
    }

    private boolean isActive(@Nullable Session candidate) {
        FirebaseUser user = getUser();
        return candidate != null && candidate == session && user != null
                && candidate.uid.equals(user.getUid());
    }

    private static boolean isServerSnapshot(SnapshotMetadata metadata) {
        return !metadata.isFromCache() && !metadata.hasPendingWrites();
    }

    private void setWaiting() {
        if (status == Status.PENDING || status == Status.SYNCING) {
            return;
        }
        beginWaiting();
    }

    private void beginWaiting() {
        publish(Status.SYNCING);
        handler.removeCallbacks(pendingTimeout);
        handler.postDelayed(pendingTimeout, PENDING_TIMEOUT_MS);
    }

    private void fail(Session active, @Nullable Exception error) {
        active.stopListening();
        if (error instanceof SQLiteException) {
            Log.e(TAG, "Could not update SQLite during synchronization", error);
        }
        boolean denied = error instanceof FirebaseFirestoreException
                && ((FirebaseFirestoreException) error).getCode()
                == FirebaseFirestoreException.Code.PERMISSION_DENIED;
        publish(denied ? Status.DENIED : Status.FAILED);
    }

    private void publish(Status next) {
        if (status == next) {
            return;
        }
        handler.removeCallbacks(pendingTimeout);
        status = next;
        for (Runnable listener : new ArrayList<>(listeners)) {
            listener.run();
        }
    }

    private static Map<String, Object> encodeSet(WorkoutSet set) {
        Map<String, Object> document = new HashMap<>();
        document.put(FIELD_EXERCISE, set.getExercise().getId());
        document.put(FIELD_REPS, set.getReps());
        document.put(FIELD_PERFORMED_AT, new Timestamp(new Date(set.getPerformedAt())));
        document.put(FIELD_UPDATED_AT, new Timestamp(new Date(set.getUpdatedAt())));
        return document;
    }

    @Nullable
    private static WorkoutSet readSet(DocumentSnapshot document) {
        Object exerciseId = document.get(FIELD_EXERCISE);
        Exercise exercise = exerciseId instanceof String ? Exercise.fromId((String) exerciseId) : null;
        Long reps = readLong(document, FIELD_REPS);
        Object performedAt = document.get(FIELD_PERFORMED_AT);
        Object updatedAt = document.get(FIELD_UPDATED_AT);
        if (exercise == null || reps == null || reps < RepsPolicy.MIN_REPS
                || reps > RepsPolicy.MAX_REPS || !(performedAt instanceof Timestamp)
                || !(updatedAt instanceof Timestamp)) {
            return null;
        }
        return new WorkoutSet(-1, document.getId(), exercise, reps.intValue(),
                ((Timestamp) performedAt).toDate().getTime(),
                ((Timestamp) updatedAt).toDate().getTime());
    }

    @Nullable
    private static Long readLong(DocumentSnapshot document, String field) {
        Object value = document.get(field);
        return value instanceof Long ? (Long) value : null;
    }

    private static final class Session {
        final String uid;
        final DocumentReference document;
        ListenerRegistration profileListener;
        ListenerRegistration setsListener;
        int generation;
        boolean profileReady;
        boolean setsReady;
        boolean refreshAfterWrite;

        Session(String uid, DocumentReference document) {
            this.uid = uid;
            this.document = document;
        }

        void stopListening() {
            generation++;
            profileReady = false;
            setsReady = false;
            if (profileListener != null) {
                profileListener.remove();
                profileListener = null;
            }
            if (setsListener != null) {
                setsListener.remove();
                setsListener = null;
            }
        }
    }
}
