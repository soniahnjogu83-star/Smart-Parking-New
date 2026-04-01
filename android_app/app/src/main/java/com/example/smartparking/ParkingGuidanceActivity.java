package com.example.smartparking;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.core.content.ContextCompat;
import android.content.Intent;
import com.google.android.material.button.MaterialButton;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.SetOptions;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;


public class ParkingGuidanceActivity extends AppCompatActivity {

    private static final String TAG = "ParkingGuidanceActivity";
    private static final long ESTIMATED_DRIVE_TIME_MS = 30000; // 30 seconds estimated drive time

    // ── Firebase ───────────────────────────────────────────────────────────
    private FirebaseFirestore db;

    // ── Slot identifiers ───────────────────────────────────────────────────
    private String backendSlotId;
    private String displaySlotId;
    private String reservationId;

    // ── Views ──────────────────────────────────────────────────────────────
    private TextView tvTitle, tvInstruction, tvSensorBadge, tvDistance, tvProgress;
    private MaterialButton btnManualArrival;
    private FrameLayout mapContainer;
    private View movingDot;
    private View slotFrame;
    private TextView entranceLabel;

    // ── State ──────────────────────────────────────────────────────────────
    private final List<ListenerRegistration> listeners = new ArrayList<>();
    private boolean arrivalConfirmed = false;
    private long arrivalTimeMs = 0;
    private boolean isSlotBooked = false;
    private boolean isSlotOccupied = false;
    private long navigationStartTime = 0;
    private boolean isNavigating = false;

    // ── Animation ───────────────────────────────────────────────────────────
    private ObjectAnimator progressAnimator;
    private Handler navigationHandler = new Handler(Looper.getMainLooper());
    private Runnable navigationRunnable;
    private Handler pulseHandler = new Handler(Looper.getMainLooper());
    private Runnable pulseRunnable;

    // ══════════════════════════════════════════════════════════════════════
    //  Lifecycle
    // ══════════════════════════════════════════════════════════════════════

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_parking_guidance);

        db = FirebaseFirestore.getInstance();

        backendSlotId = getIntent().getStringExtra("slotId");
        displaySlotId = getIntent().getStringExtra("displaySlotId");
        reservationId = getIntent().getStringExtra("reservationId");

        if (backendSlotId == null) backendSlotId = "P1";
        if (displaySlotId == null) displaySlotId = "V01";

        initViews();
        setupToolbar();
        createGuidanceMap();
        attachSlotListener();
        checkExistingArrival();
    }

    private void initViews() {
        tvTitle = findViewById(R.id.tvGuidanceTitle);
        tvInstruction = findViewById(R.id.tvLiveInstruction);
        tvSensorBadge = findViewById(R.id.tvSensorBadge);
        tvDistance = findViewById(R.id.tvDistance);
        tvProgress = findViewById(R.id.tvProgress);
        btnManualArrival = findViewById(R.id.btnManualArrival);
        mapContainer = findViewById(R.id.mapContainer);

        btnManualArrival.setOnClickListener(v -> handleButtonClick());
    }

    private void setupToolbar() {
        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null)
            getSupportActionBar().setTitle("Navigate to " + displaySlotId);
        toolbar.setNavigationOnClickListener(v -> finish());
    }

    // ══════════════════════════════════════════════════════════════════════
    //  Button Handler
    // ══════════════════════════════════════════════════════════════════════

    private void handleButtonClick() {
        if (!isSlotBooked && !isSlotOccupied) {
            // Navigate to VIPParkingActivity to book slot
            Intent intent = new Intent(this, VIPParkingActivity.class);
            startActivity(intent);
            finish();
        } else if (isSlotBooked && !arrivalConfirmed) {
            // Manual arrival confirmation
            confirmArrival(false);
        }
    }

    // ══════════════════════════════════════════════════════════════════════
    //  Animated Guidance Map
    // ══════════════════════════════════════════════════════════════════════

    private void createGuidanceMap() {
        mapContainer.removeAllViews();

        int roadWidth = dpToPx(50);
        int roadHeight = dpToPx(280);
        int marginTop = dpToPx(60);

        // Create road background
        View roadBg = new View(this);
        FrameLayout.LayoutParams roadParams = new FrameLayout.LayoutParams(roadWidth, roadHeight);
        roadParams.gravity = android.view.Gravity.CENTER_HORIZONTAL | android.view.Gravity.TOP;
        roadParams.topMargin = marginTop;
        roadBg.setLayoutParams(roadParams);
        GradientDrawable roadDrawable = new GradientDrawable();
        roadDrawable.setColor(0xFF333333);
        roadDrawable.setCornerRadius(dpToPx(25));
        roadBg.setBackground(roadDrawable);
        mapContainer.addView(roadBg);

        // Create lane markings (dashed line)
        for (int i = 0; i < 6; i++) {
            View dash = new View(this);
            FrameLayout.LayoutParams dashParams = new FrameLayout.LayoutParams(dpToPx(4), dpToPx(30));
            dashParams.gravity = android.view.Gravity.CENTER_HORIZONTAL | android.view.Gravity.TOP;
            dashParams.topMargin = marginTop + dpToPx(20) + (i * dpToPx(45));
            dash.setLayoutParams(dashParams);
            dash.setBackgroundColor(0xFFFFFFFF);
            dash.setAlpha(0.7f);
            mapContainer.addView(dash);
        }

        // Entrance label with arrow
        entranceLabel = new TextView(this);
        FrameLayout.LayoutParams entranceParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        entranceParams.gravity = android.view.Gravity.CENTER_HORIZONTAL | android.view.Gravity.TOP;
        entranceParams.topMargin = dpToPx(20);
        entranceLabel.setLayoutParams(entranceParams);
        entranceLabel.setText("▼ ENTRANCE");
        entranceLabel.setTextColor(0xFF00BFFF);
        entranceLabel.setTextSize(14f);
        entranceLabel.setTypeface(null, android.graphics.Typeface.BOLD);
        entranceLabel.setPadding(dpToPx(16), dpToPx(8), dpToPx(16), dpToPx(8));
        GradientDrawable entranceBg = new GradientDrawable();
        entranceBg.setColor(0xFF1A1A1A);
        entranceBg.setStroke(dpToPx(2), 0xFF00BFFF);
        entranceBg.setCornerRadius(dpToPx(8));
        entranceLabel.setBackground(entranceBg);
        mapContainer.addView(entranceLabel);

        // Slot frame at bottom
        slotFrame = new View(this);
        int slotSize = dpToPx(90);
        FrameLayout.LayoutParams slotParams = new FrameLayout.LayoutParams(slotSize, slotSize);
        slotParams.gravity = android.view.Gravity.CENTER_HORIZONTAL | android.view.Gravity.TOP;
        slotParams.topMargin = marginTop + roadHeight - (slotSize / 2);
        slotFrame.setLayoutParams(slotParams);
        updateSlotAppearance();
        slotFrame.setElevation(dpToPx(12));
        mapContainer.addView(slotFrame);

        // Slot label
        TextView slotLabel = new TextView(this);
        FrameLayout.LayoutParams labelParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        labelParams.gravity = android.view.Gravity.CENTER_HORIZONTAL | android.view.Gravity.TOP;
        labelParams.topMargin = marginTop + roadHeight + (slotSize / 2) + dpToPx(12);
        slotLabel.setLayoutParams(labelParams);
        slotLabel.setText(displaySlotId);
        slotLabel.setTextColor(0xFFFFFFFF);
        slotLabel.setTextSize(18f);
        slotLabel.setTypeface(null, android.graphics.Typeface.BOLD);
        mapContainer.addView(slotLabel);

        // Moving dot (car indicator)
        movingDot = new View(this);
        int dotSize = dpToPx(24);
        FrameLayout.LayoutParams dotParams = new FrameLayout.LayoutParams(dotSize, dotSize);
        dotParams.gravity = android.view.Gravity.CENTER_HORIZONTAL | android.view.Gravity.TOP;
        dotParams.topMargin = marginTop + dpToPx(10);
        movingDot.setLayoutParams(dotParams);

        GradientDrawable dotDrawable = new GradientDrawable();
        dotDrawable.setShape(GradientDrawable.OVAL);
        dotDrawable.setColor(0xFF00BFFF);
        dotDrawable.setStroke(dpToPx(3), 0xFFFFFFFF);
        movingDot.setBackground(dotDrawable);
        movingDot.setElevation(dpToPx(20));
        movingDot.setAlpha(0f); // Hidden initially
        mapContainer.addView(movingDot);

        // Progress text
        if (tvProgress != null) {
            tvProgress.setText("Tap 'Navigate Here' to start guidance");
        }

        updateGuidanceText();
    }

    private void startNavigation() {
        if (isNavigating || arrivalConfirmed) return;

        isNavigating = true;
        navigationStartTime = SystemClock.elapsedRealtime();
        movingDot.setAlpha(1f);
        entranceLabel.setAlpha(0.5f);

        // Animate dot based on estimated drive time
        int roadHeight = dpToPx(280);
        int travelDistance = roadHeight - dpToPx(50);

        progressAnimator = ObjectAnimator.ofFloat(movingDot, "translationY", 0, travelDistance);
        progressAnimator.setDuration(ESTIMATED_DRIVE_TIME_MS);
        progressAnimator.setInterpolator(new LinearInterpolator());

        progressAnimator.addUpdateListener(animation -> {
            float fraction = animation.getAnimatedFraction();
            int progressPercent = (int) (fraction * 100);
            updateProgressText(progressPercent);

            // Pulse effect on dot
            float pulse = 1.0f + (0.2f * (float) Math.sin(fraction * Math.PI * 8));
            movingDot.setScaleX(pulse);
            movingDot.setScaleY(pulse);
        });

        progressAnimator.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                if (!arrivalConfirmed) {
                    // Reached end but no sensor confirmation yet
                    updateProgressText(100);
                    tvInstruction.setText("You've reached the slot area. Please confirm parking.");
                }
            }
        });

        progressAnimator.start();
        startSlotPulse();
    }

    private void updateProgressText(int percent) {
        if (tvProgress != null) {
            tvProgress.setText("Progress: " + percent + "%");
        }
    }

    private void jumpDotToArrival() {
        if (progressAnimator != null) {
            progressAnimator.cancel();
        }

        // Animate dot quickly to slot position
        int roadHeight = dpToPx(280);
        int travelDistance = roadHeight - dpToPx(50);

        ObjectAnimator jumpAnimator = ObjectAnimator.ofFloat(movingDot, "translationY",
                movingDot.getTranslationY(), travelDistance);
        jumpAnimator.setDuration(500);
        jumpAnimator.setInterpolator(new LinearInterpolator());
        jumpAnimator.start();

        updateProgressText(100);
    }

    private void startSlotPulse() {
        pulseRunnable = new Runnable() {
            boolean growing = true;
            @Override
            public void run() {
                if (arrivalConfirmed || slotFrame == null) return;

                float scale = growing ? 1.15f : 1.0f;
                slotFrame.animate()
                        .scaleX(scale)
                        .scaleY(scale)
                        .setDuration(600)
                        .setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator())
                        .start();

                growing = !growing;
                pulseHandler.postDelayed(this, 600);
            }
        };
        pulseHandler.post(pulseRunnable);
    }

    private void updateSlotAppearance() {
        if (slotFrame == null) return;

        GradientDrawable drawable = new GradientDrawable();
        int color;
        if (isSlotOccupied) {
            color = ContextCompat.getColor(this, android.R.color.holo_red_dark);
        } else if (isSlotBooked) {
            color = ContextCompat.getColor(this, android.R.color.holo_orange_dark);
        } else {
            color = ContextCompat.getColor(this, R.color.green);
        }
        drawable.setColor(color);
        drawable.setStroke(dpToPx(4), 0xFFFFFFFF);
        drawable.setCornerRadius(dpToPx(12));
        slotFrame.setBackground(drawable);
    }

    private void updateGuidanceText() {
        if (isSlotOccupied) {
            tvTitle.setText("Slot " + displaySlotId + " is Occupied");
            tvInstruction.setText("A car is currently parked here. Please choose another slot.");
            tvSensorBadge.setText("● OCCUPIED");
            tvSensorBadge.setTextColor(ContextCompat.getColor(this, android.R.color.holo_red_dark));
            tvDistance.setText("Unavailable");
            if (tvProgress != null) tvProgress.setVisibility(View.GONE);
            btnManualArrival.setEnabled(false);
            btnManualArrival.setText("Slot Occupied");
        } else if (isSlotBooked) {
            tvTitle.setText("Navigate to " + displaySlotId);
            tvInstruction.setText("Follow the blue dot to your reserved slot.");
            tvSensorBadge.setText("● RESERVED");
            tvSensorBadge.setTextColor(ContextCompat.getColor(this, android.R.color.holo_orange_dark));
            tvDistance.setText("~50m straight ahead");
            if (tvProgress != null) {
                tvProgress.setVisibility(View.VISIBLE);
                tvProgress.setText("Ready to navigate");
            }
            btnManualArrival.setEnabled(true);
            btnManualArrival.setText("Start Navigation");
        } else {
            tvTitle.setText("Slot " + displaySlotId + " Available");
            tvInstruction.setText("This slot is free. Book it now.");
            tvSensorBadge.setText("● AVAILABLE");
            tvSensorBadge.setTextColor(ContextCompat.getColor(this, R.color.green));
            tvDistance.setText("~50m from entrance");
            if (tvProgress != null) tvProgress.setVisibility(View.GONE);
            btnManualArrival.setEnabled(true);
            btnManualArrival.setText("Book This Slot");
        }
    }

    // ══════════════════════════════════════════════════════════════════════
    //  Firestore Listeners
    // ══════════════════════════════════════════════════════════════════════

    private void attachSlotListener() {
        ListenerRegistration reg = db.collection("slots")
                .document(backendSlotId)
                .addSnapshotListener((snapshot, e) -> {
                    if (e != null || snapshot == null || !snapshot.exists()) return;

                    boolean occupied = Boolean.TRUE.equals(snapshot.getBoolean("occupied"));
                    boolean reserved = Boolean.TRUE.equals(snapshot.getBoolean("reserved"));

                    Long start = snapshot.getLong("reservationStart");
                    Long end = snapshot.getLong("reservationEnd");
                    long now = System.currentTimeMillis();
                    boolean activeReservation = (start != null && end != null &&
                            now >= start && now < end);

                    boolean wasOccupied = isSlotOccupied;
                    isSlotOccupied = occupied;
                    isSlotBooked = reserved && activeReservation;

                    runOnUiThread(() -> {
                        updateSlotAppearance();

                        // If just became occupied and we were navigating, jump dot to end
                        if (occupied && !wasOccupied && isNavigating && !arrivalConfirmed) {
                            jumpDotToArrival();
                            confirmArrival(true);
                        } else if (!isSlotBooked && !isSlotOccupied) {
                            updateGuidanceText();
                        } else if (!arrivalConfirmed) {
                            updateGuidanceText();
                        }
                    });
                });

        listeners.add(reg);
    }

    private void checkExistingArrival() {
        db.collection("arrivals").document(backendSlotId).get()
                .addOnSuccessListener(doc -> {
                    if (doc.exists() && Boolean.TRUE.equals(doc.getBoolean("arrived"))) {
                        Long ts = doc.getLong("arrivalTime");
                        arrivalTimeMs = ts != null ? ts : 0;
                        arrivalConfirmed = true;
                        runOnUiThread(() -> {
                            stopAnimations();
                            applyArrivedUiState();
                        });
                    }
                });
    }

    // ══════════════════════════════════════════════════════════════════════
    //  Arrival Confirmation
    // ══════════════════════════════════════════════════════════════════════

    private void confirmArrival(boolean autoDetected) {
        if (arrivalConfirmed) return;
        arrivalConfirmed = true;
        arrivalTimeMs = System.currentTimeMillis();

        stopAnimations();

        String timeStr = formatTime(arrivalTimeMs);
        tvTitle.setText("✓ Arrived at " + displaySlotId);
        tvInstruction.setText(autoDetected
                ? "Sensor confirmed your arrival."
                : "You confirmed arrival.");
        tvSensorBadge.setText("● PARKED at " + timeStr);
        tvSensorBadge.setTextColor(ContextCompat.getColor(this, android.R.color.holo_red_dark));
        if (tvProgress != null) {
            tvProgress.setText("Arrived");
        }

        applyArrivedUiState();
        storeArrivalInFirestore(autoDetected);
        markSlotOccupied();
    }

    private void stopAnimations() {
        if (progressAnimator != null) {
            progressAnimator.cancel();
        }
        if (pulseHandler != null && pulseRunnable != null) {
            pulseHandler.removeCallbacks(pulseRunnable);
        }
        isNavigating = false;
    }

    private void applyArrivedUiState() {
        btnManualArrival.setEnabled(false);
        btnManualArrival.setText("✓ Parked");

        if (slotFrame != null) {
            slotFrame.animate().scaleX(1.0f).scaleY(1.0f).setDuration(300).start();
            updateSlotAppearance();
        }

        if (movingDot != null) {
            movingDot.setAlpha(0.5f);
        }
    }

    private void storeArrivalInFirestore(boolean autoDetected) {
        Map<String, Object> data = new HashMap<>();
        data.put("arrived", true);
        data.put("arrivalTime", arrivalTimeMs);
        data.put("slotId", backendSlotId);
        data.put("autoDetected", autoDetected);
        data.put("userId", getCurrentUserId());
        if (reservationId != null) data.put("reservationId", reservationId);

        db.collection("arrivals").document(backendSlotId)
                .set(data, SetOptions.merge())
                .addOnSuccessListener(v -> Log.d(TAG, "Arrival stored"))
                .addOnFailureListener(e -> Log.e(TAG, "Failed to store arrival: " + e.getMessage()));

        if (reservationId != null) {
            db.collection("reservations").document(reservationId)
                    .update("arrived", true, "arrivalTime", arrivalTimeMs, "status", "Active")
                    .addOnFailureListener(e -> Log.e(TAG, "Failed to update reservation: " + e.getMessage()));
        }
    }

    private void markSlotOccupied() {
        Map<String, Object> update = new HashMap<>();
        update.put("occupied", true);
        update.put("occupiedBy", getCurrentUserId());
        update.put("occupiedSince", arrivalTimeMs);
        update.put("lastUpdated", System.currentTimeMillis());

        db.collection("slots").document(backendSlotId)
                .set(update, SetOptions.merge())
                .addOnSuccessListener(v -> Log.d(TAG, "Slot marked occupied"))
                .addOnFailureListener(e -> Log.e(TAG, "Failed to update slot: " + e.getMessage()));
    }

    // ══════════════════════════════════════════════════════════════════════
    //  Helpers
    // ══════════════════════════════════════════════════════════════════════

    private int dpToPx(int dp) {
        return (int) (dp * getResources().getDisplayMetrics().density);
    }

    private String getCurrentUserId() {
        com.google.firebase.auth.FirebaseUser user =
                com.google.firebase.auth.FirebaseAuth.getInstance().getCurrentUser();
        return user != null ? user.getUid() : "anonymous";
    }

    private String formatTime(long ts) {
        return new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date(ts));
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        stopAnimations();
        for (ListenerRegistration reg : listeners) reg.remove();
    }
}