package com.example.smartparking;

import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FirebaseFirestore;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;

public class PaymentActivity extends AppCompatActivity {
    private FirebaseAuth auth;
    private FirebaseFirestore db;
    private TextInputEditText etCard, etName;
    private TextView tvAmount, tvTotalAmount;
    private double amount;
    private String plateNumber, vehicleType, parkingType, slotId, displaySlotId;
    private long startTime, endTime;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_payment);

        auth = FirebaseAuth.getInstance();
        db = FirebaseFirestore.getInstance();

        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        toolbar.setNavigationOnClickListener(v -> finish());

        // Get all extras from ReservationActivity
        amount = getIntent().getDoubleExtra("amount", 20.0);
        plateNumber = getIntent().getStringExtra("plateNumber");
        vehicleType = getIntent().getStringExtra("vehicleType");
        parkingType = getIntent().getStringExtra("parkingType");
        slotId = getIntent().getStringExtra("slotId");
        displaySlotId = getIntent().getStringExtra("displaySlotId");
        startTime = getIntent().getLongExtra("startTime", System.currentTimeMillis());
        endTime = getIntent().getLongExtra("endTime", System.currentTimeMillis());

        etCard = findViewById(R.id.etCard);
        etName = findViewById(R.id.etName);
        tvAmount = findViewById(R.id.tvAmount);
        tvTotalAmount = findViewById(R.id.tvTotalAmount);
        MaterialButton btnPay = findViewById(R.id.btnPay);

        tvAmount.setText(String.format("AED %.2f", amount));
        tvTotalAmount.setText(String.format("AED %.2f", amount));

        btnPay.setOnClickListener(v -> processSimulatedPayment());
    }

    private void processSimulatedPayment() {
        String name = etName.getText().toString().trim();
        String card = etCard.getText().toString().trim();

        if (name.isEmpty() || card.isEmpty()) {
            Toast.makeText(this, "Please fill in card details", Toast.LENGTH_SHORT).show();
            return;
        }

        final AlertDialog loading = new AlertDialog.Builder(this)
                .setMessage("Contacting Bank...")
                .setCancelable(false)
                .show();

        new Handler().postDelayed(() -> {
            loading.setMessage("Securing Transaction...");
            new Handler().postDelayed(() -> {
                loading.dismiss();
                saveBookingToSlot();
            }, 1500);
        }, 1500);
    }


    private void saveBookingToSlot() {
        if (auth.getCurrentUser() == null) {
            Toast.makeText(this, "Please log in", Toast.LENGTH_SHORT).show();
            return;
        }

        String bookingId = "BK-" + (1000 + new Random().nextInt(9000));

        // Prepare all booking data to store in slots/P1
        Map<String, Object> slotUpdates = new HashMap<>();
        slotUpdates.put("reserved", true);
        slotUpdates.put("reservedBy", auth.getCurrentUser().getUid());
        slotUpdates.put("reservationStart", startTime);
        slotUpdates.put("reservationEnd", endTime);
        slotUpdates.put("amountPaid", amount);
        slotUpdates.put("bookingId", bookingId);
        slotUpdates.put("plateNumber", plateNumber);
        slotUpdates.put("vehicleType", vehicleType);
        slotUpdates.put("parkingType", parkingType);
        slotUpdates.put("lastUpdated", System.currentTimeMillis());

        // Use slotId (should be "P1") - write directly to slots collection
        String backendSlotId = (slotId != null) ? slotId : "P1";

        db.collection("slots").document(backendSlotId)
                .update(slotUpdates)
                .addOnSuccessListener(aVoid -> {
                    showReceiptDialog(bookingId);
                })
                .addOnFailureListener(e -> {
                    // If update fails (e.g., document doesn't exist), try to create it
                    db.collection("slots").document(backendSlotId)
                            .set(slotUpdates)
                            .addOnSuccessListener(aVoid2 -> showReceiptDialog(bookingId))
                            .addOnFailureListener(e2 -> {
                                Toast.makeText(this, "Failed to save booking: " + e2.getMessage(), Toast.LENGTH_SHORT).show();
                            });
                });
    }

    private void showReceiptDialog(String bookingId) {
        View receiptView = LayoutInflater.from(this).inflate(R.layout.dialog_receipt, null);

        TextView tvReceiptId = receiptView.findViewById(R.id.tvReceiptId);
        TextView tvReceiptDate = receiptView.findViewById(R.id.tvReceiptDate);
        TextView tvReceiptPlate = receiptView.findViewById(R.id.tvReceiptPlate);
        TextView tvReceiptType = receiptView.findViewById(R.id.tvReceiptType);
        TextView tvReceiptAmount = receiptView.findViewById(R.id.tvReceiptAmount);
        MaterialButton btnDownload = receiptView.findViewById(R.id.btnDownload);
        MaterialButton btnGoToMap = receiptView.findViewById(R.id.btnGoToMap);

        tvReceiptId.setText("Booking ID: " + bookingId);
        tvReceiptDate.setText("Date: " + new java.util.Date().toString());
        tvReceiptPlate.setText("Vehicle: " + (plateNumber != null ? plateNumber : "N/A") + " (" + (vehicleType != null ? vehicleType : "N/A") + ")");
        tvReceiptType.setText("Parking: " + (parkingType != null ? parkingType : "VIP") + " (Slot: " + (displaySlotId != null ? displaySlotId : "V01") + ")");
        tvReceiptAmount.setText("Total Paid: AED " + amount);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(receiptView)
                .setCancelable(false)
                .create();

        btnDownload.setOnClickListener(v -> {
            Toast.makeText(this, "Receipt saved to Downloads", Toast.LENGTH_SHORT).show();
        });

        btnGoToMap.setOnClickListener(v -> {
            dialog.dismiss();
            Intent intent = new Intent(this, DashboardActivity.class);
            intent.setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP);
            startActivity(intent);
            finish();
        });

        dialog.show();
    }
}