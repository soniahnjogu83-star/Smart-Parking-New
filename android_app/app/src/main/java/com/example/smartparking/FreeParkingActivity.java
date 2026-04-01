package com.example.smartparking;

import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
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

import java.util.*;



public class FreeParkingActivity extends AppCompatActivity {

    private static final String TAG = "FreeParkingActivity";

    private static final double ENTRANCE_LAT = 24.2570515;
    private static final double ENTRANCE_LNG = 55.5664444;

    private static final Map<String, double[]> SLOT_COORDS = new HashMap<String, double[]>() {{
        put("P1", new double[]{24.25710, 55.56640});
        put("P2", new double[]{24.25708, 55.56648});
        put("P3", new double[]{24.25705, 55.56640});
        put("P4", new double[]{24.25703, 55.56648});
    }};

    private static final List<String> FREE_SLOTS = Arrays.asList("P1", "P2", "P3", "P4");

    private FirebaseFirestore db;
    private GridLayout gridLayout;
    private TextView tvAvailableCount, tvTotalCount;

    private final Map<String, CardView> slotCardMap = new HashMap<>();
    private final Map<String, Boolean> sensorOccupied = new HashMap<>();

    private final List<ListenerRegistration> listeners = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_free_parking);

        db = FirebaseFirestore.getInstance();

        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) getSupportActionBar().setTitle("Free Parking");
        toolbar.setNavigationOnClickListener(v -> finish());

        gridLayout = findViewById(R.id.gridSlots);
        tvAvailableCount = findViewById(R.id.tvAvailableCount);
        tvTotalCount = findViewById(R.id.tvTotalCount);

        findViewById(R.id.btnNavigateToMall).setOnClickListener(v ->
                openMaps(ENTRANCE_LAT, ENTRANCE_LNG, "Parking Entrance"));

        tvTotalCount.setText(String.valueOf(FREE_SLOTS.size()));

        buildGrid();

        // 🔥 P1 is always FREE (demo slot)
        sensorOccupied.put("P1", false);

        attachSensorListeners();
    }

    // ───────────────────────── GRID ─────────────────────────

    private void buildGrid() {
        gridLayout.removeAllViews();
        slotCardMap.clear();
        gridLayout.setColumnCount(2);

        for (String slotId : FREE_SLOTS) {
            CardView card = buildSlotCard(slotId);
            slotCardMap.put(slotId, card);

            GridLayout.LayoutParams p = new GridLayout.LayoutParams();
            p.width = 0;
            p.height = ViewGroup.LayoutParams.WRAP_CONTENT;
            p.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1, 1f);
            p.setMargins(12, 12, 12, 12);

            card.setLayoutParams(p);
            gridLayout.addView(card);
        }
    }

    private CardView buildSlotCard(String slotId) {
        CardView card = new CardView(this);
        card.setRadius(16f);
        card.setCardElevation(6f);
        card.setCardBackgroundColor(ContextCompat.getColor(this, R.color.green));

        android.widget.LinearLayout inner = new android.widget.LinearLayout(this);
        inner.setOrientation(android.widget.LinearLayout.VERTICAL);
        inner.setGravity(Gravity.CENTER);
        inner.setPadding(8, 40, 8, 40);

        TextView label = new TextView(this);
        label.setText(slotId);
        label.setTextColor(0xFFFFFFFF);
        label.setTextSize(24f);
        label.setTypeface(null, Typeface.BOLD);

        TextView sub = new TextView(this);
        sub.setTag("sub_" + slotId);
        sub.setText(slotId.equals("P1") ? "● DEMO SLOT" : "● LIVE SENSOR");
        sub.setTextColor(0xCCFFFFFF);
        sub.setTextSize(10f);
        sub.setPadding(0, 6, 0, 0);

        inner.addView(label);
        inner.addView(sub);
        card.addView(inner);

        card.setOnClickListener(v -> showSlotDialog(slotId));

        return card;
    }

    // ───────────────────────── SENSOR ─────────────────────────

    private void attachSensorListeners() {
        for (String slotId : FREE_SLOTS) {

            // 🔥 SKIP P1 (no sensor)
            if (slotId.equals("P1")) {
                Log.d(TAG, "P1 is demo slot — no sensor attached");

                runOnUiThread(() -> {
                    refreshCard("P1");
                    refreshCounter();
                });
                continue;
            }

            ListenerRegistration reg = db.collection("slots")
                    .document(slotId)
                    .addSnapshotListener((snap, e) -> {

                        if (e != null) {
                            Log.e(TAG, "Sensor error for " + slotId + ": " + e.getMessage());
                            return;
                        }

                        if (snap == null || !snap.exists()) {
                            createDefaultSlotDocument(slotId);
                            return;
                        }

                        boolean occupied = Boolean.TRUE.equals(snap.getBoolean("occupied"));
                        sensorOccupied.put(slotId, occupied);

                        Log.d(TAG, slotId + " → " + (occupied ? "OCCUPIED" : "FREE"));

                        runOnUiThread(() -> {
                            refreshCard(slotId);
                            refreshCounter();
                        });
                    });

            listeners.add(reg);
        }
    }

    private void createDefaultSlotDocument(String slotId) {
        Map<String, Object> data = new HashMap<>();
        data.put("occupied", false);
        data.put("slotId", slotId);

        db.collection("slots").document(slotId).set(data);
    }

    // ───────────────────────── UI ─────────────────────────

    private void refreshCard(String slotId) {
        CardView card = slotCardMap.get(slotId);
        if (card == null) return;

        boolean occupied = Boolean.TRUE.equals(sensorOccupied.get(slotId));

        card.setCardBackgroundColor(occupied
                ? ContextCompat.getColor(this, android.R.color.holo_red_dark)
                : ContextCompat.getColor(this, R.color.green));

        TextView sub = card.findViewWithTag("sub_" + slotId);

        if (sub != null) {
            if (slotId.equals("P1")) {
                sub.setText("● DEMO SLOT (Always Free)");
            } else {
                sub.setText(occupied ? "● OCCUPIED (Sensor)" : "● LIVE — FREE");
            }
        }
    }

    private void refreshCounter() {
        long available = 0;

        for (String slotId : FREE_SLOTS) {
            if (!Boolean.TRUE.equals(sensorOccupied.get(slotId))) {
                available++;
            }
        }

        tvAvailableCount.setText(String.valueOf(available));
    }

    // ───────────────────────── DIALOG ─────────────────────────

    private void showSlotDialog(String slotId) {
        boolean occupied = Boolean.TRUE.equals(sensorOccupied.get(slotId));

        if (occupied) {
            new MaterialAlertDialogBuilder(this)
                    .setTitle("Slot " + slotId + " — OCCUPIED")
                    .setMessage("Sensor detected a vehicle here.")
                    .setPositiveButton("OK", null)
                    .show();
        } else {
            new MaterialAlertDialogBuilder(this)
                    .setTitle("Slot " + slotId + " — AVAILABLE")
                    .setMessage(slotId.equals("P1")
                            ? "This is a demo slot (always free)."
                            : "Live free parking slot.\nNo booking required.")
                    .setPositiveButton("Navigate", (d, w) -> navigateToSlot(slotId))
                    .setNegativeButton("Close", null)
                    .show();
        }
    }

    // ───────────────────────── NAVIGATION ─────────────────────────

    private void navigateToSlot(String slotId) {
        double[] coords = SLOT_COORDS.get(slotId);

        if (coords != null) {
            Intent intent = new Intent(this, ParkingGuidanceActivity.class);
            intent.putExtra("slotId", slotId);
            intent.putExtra("parkingType", "FREE");
            startActivity(intent);
        } else {
            openMaps(ENTRANCE_LAT, ENTRANCE_LNG, "Parking Entrance");
        }
    }

    private void openMaps(double lat, double lng, String label) {
        Uri uri = Uri.parse("google.navigation:q=" + lat + "," + lng);
        startActivity(new Intent(Intent.ACTION_VIEW, uri));
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        for (ListenerRegistration r : listeners) r.remove();
    }
}