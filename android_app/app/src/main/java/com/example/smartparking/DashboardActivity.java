package com.example.smartparking;

import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.cardview.widget.CardView;
import androidx.core.view.GravityCompat;
import androidx.drawerlayout.widget.DrawerLayout;

import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.navigation.NavigationView;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;

import java.util.HashMap;
import java.util.Map;

public class DashboardActivity extends AppCompatActivity {

    private static final String TAG = "SmartParking";

    // Firebase
    private FirebaseFirestore db;
    private FirebaseAuth auth;

    // Views
    private TextView tvWelcome, tvStatusExplanation, tvAvailableSlots, tvSensorDistance;
    private View vLightRed, vLightYellow, vLightGreen;
    private CardView cardVip, cardFree, cardBookings, cardStatus;
    private DrawerLayout drawerLayout;
    private BottomNavigationView bottomNav;

    // Animation
    private final Handler animationHandler = new Handler(Looper.getMainLooper());
    private Runnable cyclingRunnable;
    private AnimatorSet activeAnimators;
    private int lastStatus = -1;

    // Firestore listeners
    private ListenerRegistration slotListener;
    private ListenerRegistration systemListener;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_dashboard);

        db = FirebaseFirestore.getInstance();
        auth = FirebaseAuth.getInstance();

        initViews();
        setupToolbar();
        setupBottomNavigation();
        setupDrawerNavigation();
        setupQuickAccessCards();
        loadUserData();
        startCyclingLights();
        attachRealtimeListener();
    }

    private void initViews() {
        tvWelcome = findViewById(R.id.tvWelcome);
        tvStatusExplanation = findViewById(R.id.tvStatusExplanation);
        tvAvailableSlots = findViewById(R.id.tvAvailableSlots);
        tvSensorDistance = findViewById(R.id.tvSensorDistance);

        vLightRed = findViewById(R.id.vLightRed);
        vLightYellow = findViewById(R.id.vLightYellow);
        vLightGreen = findViewById(R.id.vLightGreen);

        cardVip = findViewById(R.id.cardVip);
        cardFree = findViewById(R.id.cardFree);
        cardBookings = findViewById(R.id.cardBookings);
        cardStatus = findViewById(R.id.cardStatus);

        drawerLayout = findViewById(R.id.drawer_layout);
        bottomNav = findViewById(R.id.bottom_navigation);
    }

    private void setupToolbar() {
        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setTitle("Smart Parking");
        }
        toolbar.setNavigationOnClickListener(v -> drawerLayout.openDrawer(GravityCompat.START));
    }

    /**
     * Setup Bottom Navigation with Home, Profile, and Logout
     */
    private void setupBottomNavigation() {
        if (bottomNav == null) return;

        bottomNav.setOnItemSelectedListener(item -> {
            int id = item.getItemId();

            if (id == R.id.nav_home) {
                // Already on dashboard, refresh status
                refreshStatus();
                Toast.makeText(this, "Home refreshed", Toast.LENGTH_SHORT).show();
                return true;
            }
            if (id == R.id.nav_profile) {
                startActivity(new Intent(this, ProfileActivity.class));
                return true;
            }
            if (id == R.id.nav_logout) {
                performLogout();
                return true;
            }
            return false;
        });
    }

    /**
     * Perform logout and clear activity stack
     */
    private void performLogout() {
        auth.signOut();
        Intent intent = new Intent(this, HomeActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    private void setupQuickAccessCards() {
        // VIP Parking card - goes to VIP selection screen
        if (cardVip != null) {
            cardVip.setOnClickListener(v -> {
                Intent intent = new Intent(this, VIPParkingActivity.class);
                startActivity(intent);
            });
        }

        // Free Parking card
        if (cardFree != null) {
            cardFree.setOnClickListener(v -> {
                Intent intent = new Intent(this, FreeParkingActivity.class);
                startActivity(intent);
            });
        }

        // My Bookings card
        if (cardBookings != null) {
            cardBookings.setOnClickListener(v -> {
                Intent intent = new Intent(this, CancelUpdateActivity.class);
                startActivity(intent);
            });
        }

        // Status card - refresh
        if (cardStatus != null) {
            cardStatus.setOnClickListener(v -> {
                Toast.makeText(this, "Refreshing...", Toast.LENGTH_SHORT).show();
                refreshStatus();
            });
        }
    }

    /**
     * Attach real-time listener to slots/P1 for live Pi sensor data
     */
    private void attachRealtimeListener() {
        slotListener = db.collection("slots").document("P1")
                .addSnapshotListener((snapshot, error) -> {
                    if (error != null) {
                        Log.e(TAG, "Slot listener error: " + error.getMessage());
                        return;
                    }
                    if (snapshot == null || !snapshot.exists()) {
                        Log.w(TAG, "P1 document not found");
                        return;
                    }

                    // Get Pi sensor data
                    Boolean occupied = snapshot.getBoolean("occupied");
                    Boolean reserved = snapshot.getBoolean("reserved");
                    Boolean carPresent = snapshot.getBoolean("car_present");
                    Double distance = snapshot.getDouble("distance_m");

                    Log.d(TAG, "Pi update: occupied=" + occupied +
                            ", reserved=" + reserved +
                            ", car_present=" + carPresent +
                            ", distance=" + distance);

                    // Determine color based on Pi data
                    final String lightColor;
                    if (Boolean.TRUE.equals(occupied) || Boolean.TRUE.equals(carPresent)) {
                        lightColor = "red";
                    } else if (Boolean.TRUE.equals(reserved)) {
                        lightColor = "yellow";
                    } else {
                        lightColor = "green";
                    }

                    // Update UI on main thread
                    runOnUiThread(() -> {
                        applyColorToUi(lightColor);

                        // Update distance text if available
                        if (tvSensorDistance != null && distance != null) {
                            tvSensorDistance.setText(String.format("Sensor: %.2f m", distance));
                        }
                    });
                });
    }

    private void refreshStatus() {
        // Force re-read from Firestore
        db.collection("slots").document("P1").get()
                .addOnSuccessListener(doc -> {
                    if (doc.exists()) {
                        Boolean occupied = doc.getBoolean("occupied");
                        Boolean reserved = doc.getBoolean("reserved");

                        String status;
                        if (Boolean.TRUE.equals(occupied)) {
                            status = "red";
                        } else if (Boolean.TRUE.equals(reserved)) {
                            status = "yellow";
                        } else {
                            status = "green";
                        }
                        applyColorToUi(status);
                        Toast.makeText(this, "Status updated", Toast.LENGTH_SHORT).show();
                    }
                })
                .addOnFailureListener(e -> {
                    Toast.makeText(this, "Failed to refresh: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                });
    }

    private void applyColorToUi(String color) {
        switch (color) {
            case "red":
                setTrafficLight(0);
                break;
            case "yellow":
                setTrafficLight(1);
                break;
            default:
                setTrafficLight(2);
                break;
        }
    }

    private void startCyclingLights() {
        stopAnimations();
        cyclingRunnable = new Runnable() {
            int currentCyclingLight = 0;
            @Override
            public void run() {
                updateLightAlphas(currentCyclingLight);
                currentCyclingLight = (currentCyclingLight + 1) % 3;
                animationHandler.postDelayed(this, 800);
            }
        };
        animationHandler.post(cyclingRunnable);
    }

    private void updateLightAlphas(int activeIndex) {
        vLightRed.setAlpha(activeIndex == 0 ? 1.0f : 0.2f);
        vLightYellow.setAlpha(activeIndex == 1 ? 1.0f : 0.2f);
        vLightGreen.setAlpha(activeIndex == 2 ? 1.0f : 0.2f);
        scale(vLightRed, activeIndex == 0);
        scale(vLightYellow, activeIndex == 1);
        scale(vLightGreen, activeIndex == 2);
    }

    private void scale(View v, boolean active) {
        float s = active ? 1.2f : 1.0f;
        v.setScaleX(s);
        v.setScaleY(s);
    }

    private void stopAnimations() {
        if (cyclingRunnable != null) {
            animationHandler.removeCallbacks(cyclingRunnable);
            cyclingRunnable = null;
        }
        if (activeAnimators != null) {
            activeAnimators.cancel();
            activeAnimators = null;
        }
        for (View v : new View[]{vLightRed, vLightYellow, vLightGreen}) {
            if (v != null) {
                v.setScaleX(1f);
                v.setScaleY(1f);
                v.setAlpha(0.2f);
            }
        }
    }

    private void setTrafficLight(int status) {
        if (status == lastStatus) return;
        lastStatus = status;

        stopAnimations();
        updateLightAlphas(status);

        View active;
        String statusText;
        int availableCount;
        String description;

        switch (status) {
            case 0:
                active = vLightRed;
                statusText = "🔴 OCCUPIED";
                availableCount = 0;
                description = "Car detected in VIP slot";
                break;
            case 1:
                active = vLightYellow;
                statusText = "🟡 RESERVED";
                availableCount = 0;
                description = "Slot booked, awaiting arrival";
                break;
            default:
                active = vLightGreen;
                statusText = "🟢 AVAILABLE";
                availableCount = 1;
                description = "VIP slot is free";
                break;
        }

        // Animate active light
        ObjectAnimator blink = ObjectAnimator.ofFloat(active, "alpha", 1.0f, 0.4f);
        ObjectAnimator scaleX = ObjectAnimator.ofFloat(active, "scaleX", 1.2f, 1.35f);
        ObjectAnimator scaleY = ObjectAnimator.ofFloat(active, "scaleY", 1.2f, 1.35f);

        for (ObjectAnimator a : new ObjectAnimator[]{blink, scaleX, scaleY}) {
            a.setDuration(600);
            a.setRepeatCount(ValueAnimator.INFINITE);
            a.setRepeatMode(ValueAnimator.REVERSE);
        }

        activeAnimators = new AnimatorSet();
        activeAnimators.playTogether(blink, scaleX, scaleY);
        activeAnimators.setInterpolator(new AccelerateDecelerateInterpolator());
        activeAnimators.start();

        // Update text
        if (tvStatusExplanation != null) {
            tvStatusExplanation.setText(statusText);
        }
        if (tvAvailableSlots != null) {
            tvAvailableSlots.setText(availableCount + " slot available");
        }
    }

    private void setupDrawerNavigation() {
        NavigationView nav = findViewById(R.id.nav_view);
        if (nav == null) return;
        nav.setNavigationItemSelectedListener(item -> {
            int id = item.getItemId();
            Intent intent = null;

            if (id == R.id.nav_profile) {
                intent = new Intent(this, ProfileActivity.class);
            } else if (id == R.id.nav_contact) {
                intent = new Intent(this, ContactActivity.class);
            } else if (id == R.id.nav_logout) {
                performLogout();
                return true;
            }

            if (intent != null) startActivity(intent);
            drawerLayout.closeDrawer(GravityCompat.START);
            return true;
        });
    }

    private void loadUserData() {
        if (auth.getCurrentUser() == null) return;
        updateNavHeader();

        String display = auth.getCurrentUser().getDisplayName();
        String name = (display != null && !display.isEmpty()) ? display : "Driver";
        if (tvWelcome != null) {
            tvWelcome.setText("Welcome, " + name);
        }
    }

    private void updateNavHeader() {
        NavigationView nav = findViewById(R.id.nav_view);
        if (nav == null) return;
        View header = nav.getHeaderView(0);
        if (header == null) return;

        TextView name = header.findViewById(R.id.tvHeaderName);
        TextView email = header.findViewById(R.id.tvHeaderEmail);
        if (auth.getCurrentUser() != null) {
            String display = auth.getCurrentUser().getDisplayName();
            if (name != null) {
                name.setText(display != null ? display : "Driver");
            }
            if (email != null) {
                email.setText(auth.getCurrentUser().getEmail());
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Reattach listeners and refresh data when returning to dashboard
        if (slotListener == null) {
            attachRealtimeListener();
        }
        refreshStatus();
    }

    @Override
    protected void onPause() {
        super.onPause();
        // Clean up listeners when leaving dashboard
        if (slotListener != null) {
            slotListener.remove();
            slotListener = null;
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        stopAnimations();
        if (slotListener != null) slotListener.remove();
        if (systemListener != null) systemListener.remove();
    }

    @Override
    public void onBackPressed() {
        if (drawerLayout != null && drawerLayout.isDrawerOpen(GravityCompat.START)) {
            drawerLayout.closeDrawer(GravityCompat.START);
        } else {
            super.onBackPressed();
        }
    }
}