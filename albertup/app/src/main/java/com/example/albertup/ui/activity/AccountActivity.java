package com.example.albertup.ui.activity;

import android.content.Context;
import android.content.Intent;
import android.database.sqlite.SQLiteException;
import android.os.Bundle;
import android.util.Patterns;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AppCompatActivity;

import com.example.albertup.R;
import com.example.albertup.AlberTupApplication;
import com.example.albertup.cloud.CloudSync;
import com.example.albertup.data.WorkoutRepository;
import com.example.albertup.ui.util.Formats;
import com.example.albertup.ui.util.SystemBars;
import com.google.android.gms.tasks.Task;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.FirebaseNetworkException;
import com.google.firebase.FirebaseTooManyRequestsException;
import com.google.firebase.auth.AuthResult;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException;
import com.google.firebase.auth.FirebaseAuthInvalidUserException;
import com.google.firebase.auth.FirebaseAuthUserCollisionException;
import com.google.firebase.auth.FirebaseAuthWeakPasswordException;
import com.google.firebase.auth.FirebaseUser;

/** Email/password authentication and the account's Firestore synchronization status. */
public class AccountActivity extends AppCompatActivity {

    private static final int MIN_PASSWORD_LENGTH = 6;
    private final Runnable syncListener = this::render;
    private final FirebaseAuth.AuthStateListener authListener = auth -> render();

    private WorkoutRepository repository;
    private CloudSync cloud;
    private boolean busy;

    private View cardNotConfigured;
    private View signedOutGroup;
    private View signedInGroup;
    private View progressGroup;
    private TextInputLayout tilEmail;
    private TextInputLayout tilPassword;
    private TextInputEditText etEmail;
    private TextInputEditText etPassword;
    private Button btnSignIn;
    private Button btnCreateAccount;
    private Button btnRetrySync;
    private Button btnImport;
    private Button btnSignOut;
    private TextView tvSignedInAs;
    private TextView tvSyncStatus;
    private TextView tvProfileGoal;
    private TextView tvProgress;
    private TextView tvAccountMessage;

    @NonNull
    public static Intent newIntent(@NonNull Context context) {
        return new Intent(context, AccountActivity.class);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_account);
        SystemBars.applyPadding(findViewById(R.id.root), true);
        repository = WorkoutRepository.getInstance(this);
        cloud = AlberTupApplication.cloud(this);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setNavigationOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());

        cardNotConfigured = findViewById(R.id.cardNotConfigured);
        signedOutGroup = findViewById(R.id.signedOutGroup);
        signedInGroup = findViewById(R.id.signedInGroup);
        progressGroup = findViewById(R.id.progressGroup);
        tilEmail = findViewById(R.id.tilEmail);
        tilPassword = findViewById(R.id.tilPassword);
        etEmail = findViewById(R.id.etEmail);
        etPassword = findViewById(R.id.etPassword);
        btnSignIn = findViewById(R.id.btnSignIn);
        btnCreateAccount = findViewById(R.id.btnCreateAccount);
        btnRetrySync = findViewById(R.id.btnRetrySync);
        btnImport = findViewById(R.id.btnImport);
        btnSignOut = findViewById(R.id.btnSignOut);
        tvSignedInAs = findViewById(R.id.tvSignedInAs);
        tvSyncStatus = findViewById(R.id.tvSyncStatus);
        tvProfileGoal = findViewById(R.id.tvProfileGoal);
        tvProgress = findViewById(R.id.tvProgress);
        tvAccountMessage = findViewById(R.id.tvAccountMessage);

        btnSignIn.setOnClickListener(v -> submit(false));
        btnCreateAccount.setOnClickListener(v -> submit(true));
        btnRetrySync.setOnClickListener(v -> cloud.retry());
        btnImport.setOnClickListener(v -> confirmImport());
        btnSignOut.setOnClickListener(v -> signOut());
        etPassword.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                submit(false);
                return true;
            }
            return false;
        });
    }

    @Override
    protected void onStart() {
        super.onStart();
        FirebaseAuth auth = cloud.getAuth();
        if (auth != null) {
            auth.addAuthStateListener(authListener);
        }
        cloud.addListener(syncListener);
        repository.addListener(syncListener);
        render();
    }

    @Override
    protected void onStop() {
        cloud.removeListener(syncListener);
        repository.removeListener(syncListener);
        FirebaseAuth auth = cloud.getAuth();
        if (auth != null) {
            auth.removeAuthStateListener(authListener);
        }
        super.onStop();
    }

    private void render() {
        boolean configured = cloud.getAuth() != null;
        FirebaseUser user = cloud.getUser();
        cardNotConfigured.setVisibility(configured ? View.GONE : View.VISIBLE);
        signedOutGroup.setVisibility(configured && user == null ? View.VISIBLE : View.GONE);
        signedInGroup.setVisibility(user != null ? View.VISIBLE : View.GONE);
        if (user == null) {
            return;
        }
        String email = user.getEmail();
        tvSignedInAs.setText(getString(R.string.account_signed_in_as,
                email != null ? email : user.getUid()));
        WorkoutRepository.Profile profile = repository.getProfile(user.getUid());
        tvProfileGoal.setVisibility(profile == null ? View.GONE : View.VISIBLE);
        if (profile != null) {
            tvProfileGoal.setText(getString(R.string.account_profile_goal, Formats.reps(this, profile.goal)));
        }

        CloudSync.Status status = cloud.getStatus();
        tvSyncStatus.setText(status.message);
        btnRetrySync.setVisibility(status == CloudSync.Status.PENDING
                || status == CloudSync.Status.DENIED || status == CloudSync.Status.FAILED
                ? View.VISIBLE : View.GONE);
        btnImport.setVisibility(repository.hasGuestSets() ? View.VISIBLE : View.GONE);
        btnImport.setEnabled(status == CloudSync.Status.SYNCED);
    }

    private void submit(boolean createAccount) {
        FirebaseAuth auth = cloud.getAuth();
        if (busy || auth == null || auth.getCurrentUser() != null) {
            return;
        }
        String email = textOf(etEmail).trim();
        String password = textOf(etPassword);
        tilEmail.setError(null);
        tilPassword.setError(null);
        boolean valid = true;
        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            tilEmail.setError(getString(R.string.account_error_email));
            valid = false;
        }
        if (password.isEmpty() || (createAccount && password.length() < MIN_PASSWORD_LENGTH)) {
            tilPassword.setError(createAccount
                    ? getString(R.string.account_error_password_length, MIN_PASSWORD_LENGTH)
                    : getString(R.string.account_error_password_required));
            valid = false;
        }
        if (!valid) {
            Toast.makeText(this, R.string.account_error_form, Toast.LENGTH_SHORT).show();
            return;
        }

        showMessage(null);
        setBusy(true, createAccount
                ? R.string.account_progress_creating : R.string.account_progress_signing_in);
        Task<AuthResult> task = createAccount
                ? auth.createUserWithEmailAndPassword(email, password)
                : auth.signInWithEmailAndPassword(email, password);
        task.addOnCompleteListener(result -> {
            if (isDestroyed() || isFinishing()) {
                return;
            }
            setBusy(false, 0);
            if (result.isSuccessful()) {
                etPassword.setText(null);
                announce(createAccount ? R.string.account_created : R.string.account_signed_in);
            } else {
                announce(authErrorMessage(result.getException()));
            }
            render();
        });
    }

    @StringRes
    private static int authErrorMessage(@Nullable Exception error) {
        // Weak-password extends invalid-credentials, so it must be checked first.
        if (error instanceof FirebaseAuthWeakPasswordException) {
            return R.string.account_error_weak_password;
        }
        if (error instanceof FirebaseAuthUserCollisionException) {
            return R.string.account_error_email_in_use;
        }
        if (error instanceof FirebaseAuthInvalidCredentialsException
                || error instanceof FirebaseAuthInvalidUserException) {
            return R.string.account_error_credentials;
        }
        if (error instanceof FirebaseNetworkException) {
            return R.string.account_error_network;
        }
        if (error instanceof FirebaseTooManyRequestsException) {
            return R.string.account_error_too_many;
        }
        return R.string.account_error_generic;
    }

    private void confirmImport() {
        FirebaseUser user = cloud.getUser();
        if (user == null) {
            return;
        }
        String uid = user.getUid();
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.account_import)
                .setMessage(R.string.account_import_confirm)
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.action_import, (dialog, which) -> {
                    FirebaseUser currentUser = cloud.getUser();
                    if (currentUser == null || !uid.equals(currentUser.getUid())
                            || !uid.equals(repository.getOwner())) {
                        announce(R.string.error_account_changed);
                        return;
                    }
                    if (cloud.getStatus() != CloudSync.Status.SYNCED) {
                        announce(R.string.sync_pending);
                        return;
                    }
                    try {
                        repository.importGuestSets();
                        announce(R.string.account_import_done);
                    } catch (SQLiteException e) {
                        announce(R.string.error_set_storage);
                    }
                })
                .show();
    }

    private void signOut() {
        FirebaseAuth auth = cloud.getAuth();
        if (busy || auth == null || auth.getCurrentUser() == null) {
            return;
        }
        auth.signOut();
        announce(R.string.account_signed_out);
        render();
    }

    private void announce(@StringRes int message) {
        showMessage(getString(message));
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    private void setBusy(boolean value, @StringRes int progressText) {
        busy = value;
        progressGroup.setVisibility(value ? View.VISIBLE : View.GONE);
        if (value) {
            tvProgress.setText(progressText);
        }
        etEmail.setEnabled(!value);
        etPassword.setEnabled(!value);
        btnSignIn.setEnabled(!value);
        btnCreateAccount.setEnabled(!value);
        btnSignOut.setEnabled(!value);
    }

    private void showMessage(@Nullable String message) {
        tvAccountMessage.setText(message);
        tvAccountMessage.setVisibility(message == null ? View.GONE : View.VISIBLE);
    }

    @NonNull
    private static String textOf(@NonNull TextInputEditText field) {
        return field.getText() != null ? field.getText().toString() : "";
    }
}
