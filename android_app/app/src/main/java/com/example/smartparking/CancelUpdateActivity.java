package com.example.smartparking;

import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.core.content.ContextCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;


public class CancelUpdateActivity extends AppCompatActivity {

    private static final String TAG = "CancelUpdateActivity";
    private static final String BACKEND_SLOT_ID = "P1";
    private static final String DISPLAY_SLOT_ID = "V01";

    private LinearLayout llBookings;
    private FirebaseAuth auth;
    private FirebaseFirestore db;
    private ListenerRegistration slotListener;

    private final SimpleDateFormat sdf =
            new SimpleDateFormat("EEE dd MMM, HH:mm", Locale.getDefault());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_cancel_update);

        auth = FirebaseAuth.getInstance();
        db = FirebaseFirestore.getInstance();

        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) getSupportActionBar().setTitle("My Bookings");
        toolbar.setNavigationOnClickListener(v -> finish());

        llBookings = findViewById(R.id.llBookings);

        if (auth.getCurrentUser() == null) {
            showEmptyState("Please log in to view your bookings.");
            return;
        }

        loadBookingFromSlot();
    }

    /**
     * Listen to slots/P1 directly for reservation data
     */
    private void loadBookingFromSlot() {
        if (slotListener != null) {
            slotListener.remove();
        }

        slotListener = db.collection("slots").document(BACKEND_SLOT_ID)
                .addSnapshotListener((snap, error) -> {
                    if (error != null) {
                        Log.e(TAG, "Slot listener error: " + error.getMessage());
                        showEmptyState("Error loading booking data.");
                        return;
                    }

                    llBookings.removeAllViews();

                    if (snap == null || !snap.exists()) {
                        showEmptyState("No slot data available.");
                        return;
                    }

                    // Check if this slot is reserved by current user
                    Boolean reserved = snap.getBoolean("reserved");
                    String reservedBy = snap.getString("reservedBy");
                    Long reservationStart = snap.getLong("reservationStart");
                    Long reservationEnd = snap.getLong("reservationEnd");
                    String currentUserId = auth.getCurrentUser().getUid();

                    // Only show if reserved and reserved by current user
                    if (!Boolean.TRUE.equals(reserved) ||
                            !currentUserId.equals(reservedBy) ||
                            reservationStart == null ||
                            reservationEnd == null) {
                        showEmptyState("You have no active bookings.");
                        return;
                    }

                    // Build the booking card
                    buildBookingCard(snap, reservationStart, reservationEnd);
                });
    }

    private void buildBookingCard(com.google.firebase.firestore.DocumentSnapshot slotDoc,
                                  Long startMs, Long endMs) {
        View card = getLayoutInflater()
                .inflate(R.layout.item_booking, llBookings, false);

        TextView tvSlot = card.findViewById(R.id.tvBookingSlot);
        TextView tvStatus = card.findViewById(R.id.tvBookingStatus);
        TextView tvDetails = card.findViewById(R.id.tvBookingDetails);
        TextView tvLive = card.findViewById(R.id.tvLiveHardwareInfo);
        View vIndicator = card.findViewById(R.id.vLiveIndicator);
        LinearLayout llLive = card.findViewById(R.id.llLiveStatus);
        Button btnCancel = card.findViewById(R.id.btnCancel);
        MaterialButton btnNav = card.findViewById(R.id.btnNavigateSlot);

        long now = System.currentTimeMillis();
        String statusText;
        int statusColor;

        // Determine status based on time
        if (now < startMs) {
            statusText = "Upcoming";
            statusColor = ContextCompat.getColor(this, android.R.color.holo_blue_dark);
        } else if (now >= startMs && now < endMs) {
            statusText = "Active — Navigate Now";
            statusColor = ContextCompat.getColor(this, R.color.green);
        } else {
            statusText = "Expired";
            statusColor = ContextCompat.getColor(this, android.R.color.darker_gray);
        }

        tvSlot.setText("Slot " + DISPLAY_SLOT_ID + "  ★ VIP");
        tvStatus.setText(statusText);
        tvStatus.setTextColor(statusColor);

        // Build details
        StringBuilder details = new StringBuilder();
        details.append("From:     ").append(sdf.format(new Date(startMs))).append("\n");
        details.append("To:       ").append(sdf.format(new Date(endMs))).append("\n");

        // Try to get payment info if available
        Double amountPaid = slotDoc.getDouble("amountPaid");
        if (amountPaid != null && amountPaid > 0) {
            details.append("Paid:     AED ").append(String.format(Locale.getDefault(), "%.2f", amountPaid));
        }

        tvDetails.setText(details.toString());

        // Live sensor status
        llLive.setVisibility(View.VISIBLE);
        updateLiveStatus(slotDoc, tvLive, vIndicator, now, startMs, endMs);

        // Navigation button
        btnNav.setVisibility(View.VISIBLE);
        btnNav.setOnClickListener(v -> {
            Intent intent = new Intent(this, ParkingGuidanceActivity.class);
            intent.putExtra("slotId", BACKEND_SLOT_ID);
            intent.putExtra("displaySlotId", DISPLAY_SLOT_ID);
            startActivity(intent);
        });

        // Cancel button - only for upcoming or active bookings
        boolean canCancel = now < endMs;
        if (canCancel) {
            btnCancel.setVisibility(View.VISIBLE);
            btnCancel.setOnClickListener(v ->
                    new MaterialAlertDialogBuilder(this)
                            .setTitle("Cancel Booking")
                            .setMessage("Are you sure you want to cancel your reservation for Slot " + DISPLAY_SLOT_ID + "?")
                            .setPositiveButton("Yes, Cancel", (d, w) -> cancelBooking())
                            .setNegativeButton("Keep Booking", null)
                            .show()
            );
        } else {
            btnCancel.setVisibility(View.GONE);
        }

        llBookings.addView(card);
    }

    /**
     * Update the live sensor status indicator
     */
    private void updateLiveStatus(com.google.firebase.firestore.DocumentSnapshot slotDoc,
                                  TextView tvLive, View vIndicator, long now,
                                  Long startMs, Long endMs) {

        Boolean occupied = slotDoc.getBoolean("occupied");
        Boolean reserved = slotDoc.getBoolean("reserved");

        boolean isOccupied = Boolean.TRUE.equals(occupied);
        boolean isReserved = Boolean.TRUE.equals(reserved);
        boolean activeBooking = now >= startMs && now < endMs;

        if (isOccupied) {
            // RED - Car detected
            tvLive.setText("● OCCUPIED — Car detected in slot");
            tvLive.setTextColor(ContextCompat.getColor(this, android.R.color.holo_red_dark));
            vIndicator.setBackgroundResource(R.drawable.circle_red);
        } else if (activeBooking) {
            // YELLOW - Active reservation time, no car yet
            tvLive.setText("● RESERVED — Awaiting your arrival");
            tvLive.setTextColor(ContextCompat.getColor(this, android.R.color.holo_orange_dark));
            vIndicator.setBackgroundResource(R.drawable.circle_yellow);
        } else {
            // GREEN - Free (either never reserved, or reservation time expired)
            tvLive.setText("● FREE — Slot is vacant");
            tvLive.setTextColor(ContextCompat.getColor(this, R.color.green));
            vIndicator.setBackgroundResource(R.drawable.circle_green);
        }
    }

    /**
     * Cancel the booking by clearing slot data
     */
    private void cancelBooking() {
        Map<String, Object> updates = new HashMap<>();
        updates.put("reserved", false);
        updates.put("reservedBy", null);
        updates.put("reservationStart", null);
        updates.put("reservationEnd", null);
        updates.put("amountPaid", null);
        updates.put("lastUpdated", System.currentTimeMillis());

        db.collection("slots").document(BACKEND_SLOT_ID)
                .update(updates)
                .addOnSuccessListener(a -> {
                    Toast.makeText(this, "Booking cancelled.", Toast.LENGTH_SHORT).show();
                    // UI will update automatically via listener
                })
                .addOnFailureListener(e -> {
                    Toast.makeText(this, "Failed to cancel. Try again.", Toast.LENGTH_SHORT).show();
                });
    }

    private void showEmptyState(String message) {
        llBookings.removeAllViews();
        TextView tv = new TextView(this);
        tv.setText(message);
        tv.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        tv.setTextSize(16f);
        tv.setPadding(32, 120, 32, 0);
        tv.setTextColor(ContextCompat.getColor(this, android.R.color.darker_gray));
        llBookings.addView(tv);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (slotListener != null) {
            slotListener.remove();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Refresh when returning
        if (auth.getCurrentUser() != null) {
            loadBookingFromSlot();
        }
    }
}