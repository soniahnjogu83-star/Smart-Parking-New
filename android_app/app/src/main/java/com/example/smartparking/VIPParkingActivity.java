package com.example.smartparking;

import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.GridLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.cardview.widget.CardView;
import androidx.core.content.ContextCompat;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.QueryDocumentSnapshot;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;


public class VIPParkingActivity extends AppCompatActivity {

    // ── Constants ──────────────────────────────────────────────────────────
    private static final double ENTRANCE_LAT = 24.2570515;
    private static final double ENTRANCE_LNG = 55.5664444;

    /** Display names shown in the UI. */
    private static final List<String> VIP_SLOTS =
            Collections.singletonList("V01");


    private static final Map<String, String> DISPLAY_TO_BACKEND =
            new HashMap<String, String>() {{
                put("V01", "P1");
            }};

    // ── Firebase ───────────────────────────────────────────────────────────
    private FirebaseFirestore db;

    // ── UI ─────────────────────────────────────────────────────────────────
    private GridLayout gridLayout;
    private TextView   tvAvailableCount;

    private final Map<String, CardView> slotCardMap = new HashMap<>();

    // ── State (keyed by DISPLAY slot ID) ──────────────────────────────────
    private final Map<String, Boolean> sensorOccupied   = new HashMap<>();
    private final Map<String, Boolean> slotReserved     = new HashMap<>();
    private final Map<String, Boolean> bookingOccupied  = new HashMap<>();
    private final Map<String, Boolean> arrivalConfirmed = new HashMap<>();
    private final Map<String, Long> reservationStartTime = new HashMap<>();
    private final Map<String, Long> reservationEndTime   = new HashMap<>();

    // ── Listeners ──────────────────────────────────────────────────────────
    private final List<ListenerRegistration> listeners = new ArrayList<>();

    // ── Time tick (refresh booking-window colour every 30 s) ───────────────
    private final Handler  tickHandler  = new Handler(Looper.getMainLooper());
    private       Runnable tickRunnable;

    // ══════════════════════════════════════════════════════════════════════
    //  Lifecycle
    // ══════════════════════════════════════════════════════════════════════

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_vip_parking);

        db = FirebaseFirestore.getInstance();

        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null)
            getSupportActionBar().setTitle("VIP Parking");
        toolbar.setNavigationOnClickListener(v -> finish());

        gridLayout       = findViewById(R.id.gridVipSlots);
        tvAvailableCount = findViewById(R.id.tvVipAvailableCount);

        findViewById(R.id.btnNavigateVip).setOnClickListener(v ->
                openMaps(ENTRANCE_LAT, ENTRANCE_LNG, "VIP Parking Entrance"));

        buildGrid();
        attachSensorListeners();
        attachReservationListener();
        attachArrivalListener();
        startTimeTick();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        for (ListenerRegistration r : listeners) r.remove();
        if (tickRunnable != null) tickHandler.removeCallbacks(tickRunnable);
    }

    // ══════════════════════════════════════════════════════════════════════
    //  Time Tick
    // ══════════════════════════════════════════════════════════════════════

    private void startTimeTick() {
        tickRunnable = new Runnable() {
            @Override public void run() {
                refreshAllCards();
                tickHandler.postDelayed(this, 30_000);
            }
        };
        tickHandler.postDelayed(tickRunnable, 30_000);
    }

    // ══════════════════════════════════════════════════════════════════════
    //  Grid UI
    // ══════════════════════════════════════════════════════════════════════

    private void buildGrid() {
        gridLayout.removeAllViews();
        gridLayout.setColumnCount(1);

        for (String displaySlotId : VIP_SLOTS) {
            CardView card = buildSlotCard(displaySlotId);
            slotCardMap.put(displaySlotId, card);

            GridLayout.LayoutParams p = new GridLayout.LayoutParams();
            p.width  = ViewGroup.LayoutParams.MATCH_PARENT;
            p.height = ViewGroup.LayoutParams.WRAP_CONTENT;
            p.setMargins(20, 20, 20, 20);
            card.setLayoutParams(p);
            gridLayout.addView(card);
        }
    }

    private CardView buildSlotCard(String displaySlotId) {
        CardView card = new CardView(this);
        card.setRadius(16f);
        card.setCardElevation(6f);
        card.setCardBackgroundColor(ContextCompat.getColor(this, R.color.green));

        android.widget.LinearLayout inner = new android.widget.LinearLayout(this);
        inner.setOrientation(android.widget.LinearLayout.VERTICAL);
        inner.setGravity(Gravity.CENTER);
        inner.setPadding(20, 60, 20, 60);

        TextView label = new TextView(this);
        label.setText(displaySlotId);
        label.setTextColor(0xFFFFFFFF);
        label.setTextSize(26f);
        label.setTypeface(null, Typeface.BOLD);

        TextView badge = new TextView(this);
        badge.setTag("badge_" + displaySlotId);
        badge.setText("★ VIP AVAILABLE");
        badge.setTextColor(0xFFFFD700);
        badge.setTextSize(14f);

        inner.addView(label);
        inner.addView(badge);
        card.addView(inner);

        card.setOnClickListener(v -> showVipSlotDialog(displaySlotId));
        return card;
    }

    // ══════════════════════════════════════════════════════════════════════
    //  Firestore Listeners
    // ══════════════════════════════════════════════════════════════════════

    /**
     * Listens to slots/P1 (backend) and maps the result to display slot V01.
     * When occupied == true → sensor detected a car → card turns RED.
     * When reserved == true AND occupied == false → YELLOW.
     * When both false → GREEN.
     */
    private void attachSensorListeners() {
        for (String displaySlotId : VIP_SLOTS) {
            String backendSlotId = DISPLAY_TO_BACKEND.get(displaySlotId);
            if (backendSlotId == null) continue;

            ListenerRegistration reg = db.collection("slots")
                    .document(backendSlotId)
                    .addSnapshotListener((snap, e) -> {
                        if (e != null || snap == null) return;

                        boolean occupied = Boolean.TRUE.equals(snap.getBoolean("occupied"));
                        boolean reserved = Boolean.TRUE.equals(snap.getBoolean("reserved"));
                        Long start = snap.getLong("reservationStart");
                        Long end = snap.getLong("reservationEnd");

                        sensorOccupied.put(displaySlotId, occupied);
                        slotReserved.put(displaySlotId, reserved);

                        // CRITICAL FIX: If reserved is false, clear the time windows!
                        if (!reserved) {
                            reservationStartTime.put(displaySlotId, null);
                            reservationEndTime.put(displaySlotId, null);
                        } else {
                            reservationStartTime.put(displaySlotId, start);
                            reservationEndTime.put(displaySlotId, end);
                        }

                        runOnUiThread(() -> {
                            refreshCard(displaySlotId);
                            refreshCounter();
                        });
                    });

            listeners.add(reg);
        }
    }

    /**
     * Listens to all reservations.
     * Marks display slot as booking-occupied when there is an active time window now.
     */
    private void attachReservationListener() {
        ListenerRegistration reg = db.collection("reservations")
                .addSnapshotListener((snapshots, e) -> {
                    if (e != null || snapshots == null) return;

                    long now = System.currentTimeMillis();

                    // Reset
                    for (String id : VIP_SLOTS) bookingOccupied.put(id, false);

                    for (QueryDocumentSnapshot doc : snapshots) {
                        String backendSlotId = doc.getString("slotId");
                        if (backendSlotId == null) continue;

                        String displaySlotId = backendToDisplay(backendSlotId);
                        if (displaySlotId == null) continue;

                        String status = doc.getString("status");
                        if ("Cancelled".equals(status) || "Expired".equals(status)) continue;

                        Long start = doc.getLong("startTime");
                        Long end   = doc.getLong("endTime");
                        if (start == null || end == null) continue;

                        if (start <= now && now < end) {
                            bookingOccupied.put(displaySlotId, true);
                        }
                    }

                    runOnUiThread(() -> {
                        refreshAllCards();
                        refreshCounter();
                    });
                });

        listeners.add(reg);
    }


    private void attachArrivalListener() {
        ListenerRegistration reg = db.collection("arrivals")
                .addSnapshotListener((snapshots, e) -> {
                    if (e != null || snapshots == null) return;

                    // Reset ALL first - this is correct
                    for (String id : VIP_SLOTS) arrivalConfirmed.put(id, false);

                    for (QueryDocumentSnapshot doc : snapshots) {
                        String backendSlotId = doc.getString("slotId");
                        if (backendSlotId == null) continue;

                        String displaySlotId = backendToDisplay(backendSlotId);
                        if (displaySlotId == null) continue;

                        // Only mark arrived if the document explicitly says so
                        Boolean arrived = doc.getBoolean("arrived");
                        if (Boolean.TRUE.equals(arrived)) {
                            arrivalConfirmed.put(displaySlotId, true);
                        }
                    }

                    runOnUiThread(() -> {
                        refreshAllCards();
                        refreshCounter();
                    });
                });

        listeners.add(reg);
    }


    /** TRUE when a car is physically present (sensor OR arrival confirmed). */
    private boolean isOccupied(String displaySlotId) {
        return Boolean.TRUE.equals(sensorOccupied.get(displaySlotId))
                || Boolean.TRUE.equals(arrivalConfirmed.get(displaySlotId));
    }

    /** TRUE when slot has an active booking but no car yet. */
    private boolean isBooked(String displaySlotId) {
        long now = System.currentTimeMillis();

        boolean hasActiveReservation = Boolean.TRUE.equals(bookingOccupied.get(displaySlotId));
        boolean isSlotReserved = Boolean.TRUE.equals(slotReserved.get(displaySlotId));

        Long start = reservationStartTime.get(displaySlotId);
        Long end = reservationEndTime.get(displaySlotId);
        boolean withinTimeWindow = (start != null && end != null && now >= start && now < end);

        return !isOccupied(displaySlotId) &&
                (hasActiveReservation || (isSlotReserved && withinTimeWindow));
    }

    private void refreshAllCards() {
        for (String id : VIP_SLOTS) refreshCard(id);
        refreshCounter();
    }

    private void refreshCard(String displaySlotId) {
        CardView card = slotCardMap.get(displaySlotId);
        if (card == null) return;

        TextView badge = card.findViewWithTag("badge_" + displaySlotId);

        if (isOccupied(displaySlotId)) {
            // RED — car present
            card.setCardBackgroundColor(
                    ContextCompat.getColor(this, android.R.color.holo_red_dark));
            if (badge != null) {
                badge.setText("★ OCCUPIED");
                badge.setTextColor(0xFFFFFFFF);
            }
        } else if (isBooked(displaySlotId)) {
            // YELLOW — reserved, no car yet
            card.setCardBackgroundColor(
                    ContextCompat.getColor(this, android.R.color.holo_orange_dark));
            if (badge != null) {
                badge.setText("★ RESERVED");
                badge.setTextColor(0xFFFFFFFF);
            }
        } else {
            // GREEN — free
            card.setCardBackgroundColor(
                    ContextCompat.getColor(this, R.color.green));
            if (badge != null) {
                badge.setText("★ VIP AVAILABLE");
                badge.setTextColor(0xFFFFD700);
            }
        }
    }

    private void refreshCounter() {
        long available = VIP_SLOTS.stream().filter(s -> !isOccupied(s)).count();
        tvAvailableCount.setText(available + " / " + VIP_SLOTS.size() + " available");
    }

    // ══════════════════════════════════════════════════════════════════════
    //  Slot Dialog
    // ══════════════════════════════════════════════════════════════════════

    private void showVipSlotDialog(String displaySlotId) {
        if (isOccupied(displaySlotId)) {
            new MaterialAlertDialogBuilder(this)
                    .setTitle("Slot " + displaySlotId + " — OCCUPIED")
                    .setMessage("This VIP slot currently has a car parked in it.")
                    .setPositiveButton("OK", null)
                    .show();
            return;
        }

        if (isBooked(displaySlotId)) {
            new MaterialAlertDialogBuilder(this)
                    .setTitle("Slot " + displaySlotId + " — RESERVED")
                    .setMessage("This VIP slot is reserved for an upcoming booking.")
                    .setPositiveButton("OK", null)
                    .show();
            return;
        }

        // Slot is free — offer to book
        String backendSlotId = DISPLAY_TO_BACKEND.get(displaySlotId);

        new MaterialAlertDialogBuilder(this)
                .setTitle("Slot " + displaySlotId + " — AVAILABLE")
                .setMessage("VIP Parking\n\nWould you like to book this slot?")
                .setPositiveButton("Book Now", (d, w) -> {
                    Intent intent = new Intent(this, ReservationActivity.class);
                    // Pass backend ID ("P1") for all Firestore operations
                    intent.putExtra("slotId", backendSlotId);
                    // Pass display name ("V01") for UI labels
                    intent.putExtra("displaySlotId", displaySlotId);
                    startActivity(intent);
                })
                .setNegativeButton("Navigate Here", (d, w) ->
                        openMaps(ENTRANCE_LAT, ENTRANCE_LNG, "VIP Parking"))
                .show();
    }

    // ══════════════════════════════════════════════════════════════════════
    //  Helpers
    // ══════════════════════════════════════════════════════════════════════


    private String backendToDisplay(String backendSlotId) {
        for (Map.Entry<String, String> entry : DISPLAY_TO_BACKEND.entrySet()) {
            if (entry.getValue().equals(backendSlotId)) return entry.getKey();
        }
        return null;
    }

    private void openMaps(double lat, double lng, String label) {
        Uri uri = Uri.parse("google.navigation:q=" + lat + "," + lng);
        startActivity(new Intent(Intent.ACTION_VIEW, uri));
    }
}