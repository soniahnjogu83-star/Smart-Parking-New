package com.example.smartparking;

import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.os.Bundle;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FirebaseFirestore;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;


public class ReservationActivity extends AppCompatActivity {

    private static final double RATE_PER_HOUR = 3.0;

    private FirebaseAuth auth;
    private FirebaseFirestore db;
    private String backendSlotId;
    private String displaySlotId;
    private final String parkingType = "VIP";

    private TextInputEditText etPlateNumber, etVehicleType;
    private MaterialButton btnSelectDate, btnStartTime, btnEndTime, btnConfirm;
    private TextView tvSlotLabel, tvDateValue, tvStartValue, tvEndValue,
            tvHoursValue, tvRateValue, tvTotalValue;

    private final Calendar selectedDate = Calendar.getInstance();
    private final Calendar startTime = Calendar.getInstance();
    private final Calendar endTime = Calendar.getInstance();
    private boolean dateSet = false;
    private boolean startSet = false;
    private boolean endSet = false;

    private final SimpleDateFormat dateFmt =
            new SimpleDateFormat("EEE, dd MMM yyyy", Locale.getDefault());
    private final SimpleDateFormat timeFmt =
            new SimpleDateFormat("HH:mm", Locale.getDefault());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_reservation);

        auth = FirebaseAuth.getInstance();
        db = FirebaseFirestore.getInstance();

        backendSlotId = getIntent().getStringExtra("slotId");
        displaySlotId = getIntent().getStringExtra("displaySlotId");

        if (backendSlotId == null) backendSlotId = "P1";
        if (displaySlotId == null) displaySlotId = "V01";

        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null)
            getSupportActionBar().setTitle("VIP Reservation");
        toolbar.setNavigationOnClickListener(v -> finish());

        tvSlotLabel = findViewById(R.id.tvSlotLabel);
        etPlateNumber = findViewById(R.id.etPlateNumber);
        etVehicleType = findViewById(R.id.etVehicleType);
        btnSelectDate = findViewById(R.id.btnSelectDate);
        btnStartTime = findViewById(R.id.btnStartTime);
        btnEndTime = findViewById(R.id.btnEndTime);
        btnConfirm = findViewById(R.id.btnConfirmBooking);
        tvDateValue = findViewById(R.id.tvDateValue);
        tvStartValue = findViewById(R.id.tvStartValue);
        tvEndValue = findViewById(R.id.tvEndValue);
        tvHoursValue = findViewById(R.id.tvHoursValue);
        tvRateValue = findViewById(R.id.tvRateValue);
        tvTotalValue = findViewById(R.id.tvTotalValue);

        tvSlotLabel.setText("VIP Slot  " + displaySlotId);
        tvRateValue.setText("AED " + RATE_PER_HOUR + " / hr");

        btnSelectDate.setOnClickListener(v -> pickDate());
        btnStartTime.setOnClickListener(v -> pickTime(true));
        btnEndTime.setOnClickListener(v -> pickTime(false));
        btnConfirm.setOnClickListener(v -> validateAndProceed());

        updatePricingSummary();
    }

    private void pickDate() {
        DatePickerDialog d = new DatePickerDialog(this, (view, y, m, day) -> {
            selectedDate.set(y, m, day);
            startTime.set(y, m, day);
            endTime.set(y, m, day);
            dateSet = true;
            btnSelectDate.setText(dateFmt.format(selectedDate.getTime()));
            tvDateValue.setText(dateFmt.format(selectedDate.getTime()));
            updatePricingSummary();
        },
                selectedDate.get(Calendar.YEAR),
                selectedDate.get(Calendar.MONTH),
                selectedDate.get(Calendar.DAY_OF_MONTH));
        d.getDatePicker().setMinDate(System.currentTimeMillis() - 1000);
        d.show();
    }

    private void pickTime(boolean isStart) {
        Calendar target = isStart ? startTime : endTime;
        new TimePickerDialog(this, (view, hour, minute) -> {
            target.set(Calendar.HOUR_OF_DAY, hour);
            target.set(Calendar.MINUTE, minute);
            target.set(Calendar.SECOND, 0);
            target.set(Calendar.MILLISECOND, 0);
            if (isStart) {
                startSet = true;
                btnStartTime.setText(timeFmt.format(target.getTime()));
                tvStartValue.setText(timeFmt.format(target.getTime()));
            } else {
                endSet = true;
                btnEndTime.setText(timeFmt.format(target.getTime()));
                tvEndValue.setText(timeFmt.format(target.getTime()));
            }
            updatePricingSummary();
        }, target.get(Calendar.HOUR_OF_DAY), target.get(Calendar.MINUTE), true).show();
    }

    private void updatePricingSummary() {
        if (!dateSet || !startSet || !endSet) {
            tvHoursValue.setText("--");
            tvTotalValue.setText("AED --");
            return;
        }
        long diffMs = endTime.getTimeInMillis() - startTime.getTimeInMillis();
        double hours = diffMs / (1000.0 * 60 * 60);
        if (hours <= 0) {
            tvHoursValue.setText("Invalid");
            tvTotalValue.setText("AED --");
            return;
        }
        double amount = Math.ceil(hours) * RATE_PER_HOUR;
        tvHoursValue.setText(String.format(Locale.getDefault(), "%.1f hrs", hours));
        tvTotalValue.setText(String.format(Locale.getDefault(), "AED %.2f", amount));
    }

    private void validateAndProceed() {
        String plate = etPlateNumber.getText() != null
                ? etPlateNumber.getText().toString().trim() : "";
        String vehicle = etVehicleType.getText() != null
                ? etVehicleType.getText().toString().trim() : "";

        if (plate.isEmpty()) { toast("Enter plate number"); return; }
        if (vehicle.isEmpty()) { toast("Enter vehicle type"); return; }
        if (!dateSet || !startSet || !endSet) { toast("Set date and time"); return; }
        if (endTime.getTimeInMillis() <= startTime.getTimeInMillis()) {
            toast("End time must be after start time"); return;
        }
        if (auth.getCurrentUser() == null) {
            toast("Please log in to make a reservation"); return;
        }

        showExpiryWarning(plate, vehicle);
    }

    private void showExpiryWarning(String plate, String vehicle) {
        double hours = (endTime.getTimeInMillis() - startTime.getTimeInMillis())
                / (1000.0 * 60 * 60);
        double amount = Math.ceil(hours) * RATE_PER_HOUR;

        new MaterialAlertDialogBuilder(this)
                .setTitle("Important — Before You Pay")
                .setMessage(
                        "Your reservation for Slot " + displaySlotId
                                + " expires at " + timeFmt.format(endTime.getTime()) + ".\n\n"
                                + "When your time is up you will receive a notification.\n"
                                + "You can then:\n"
                                + "  • Collect your car and leave, or\n"
                                + "  • Pay AED " + String.format(Locale.getDefault(), "%.2f", amount)
                                + " again to extend your booking.\n\n"
                                + "Total due now:  AED " + String.format(Locale.getDefault(), "%.2f", amount)
                )
                .setPositiveButton("Proceed to Payment",
                        (d, w) -> checkConflictAndGoToPayment(plate, vehicle))
                .setNegativeButton("Edit Booking", null)
                .show();
    }

    /**
     * Check for conflicts and go directly to payment
     * NO reservation created - payment will write to slots/P1
     */
    private void checkConflictAndGoToPayment(String plate, String vehicle) {
        btnConfirm.setEnabled(false);
        btnConfirm.setText("Checking availability...");

        final long startMs = startTime.getTimeInMillis();
        final long endMs = endTime.getTimeInMillis();

        // Check if slot is available
        db.collection("slots").document(backendSlotId).get()
                .addOnSuccessListener(slotDoc -> {
                    boolean sensorOccupied = Boolean.TRUE.equals(slotDoc.getBoolean("occupied"));
                    boolean slotCurrentlyReserved = Boolean.TRUE.equals(slotDoc.getBoolean("reserved"));

                    // Check if existing reservation has expired
                    Long existingEndTime = slotDoc.getLong("reservationEnd");
                    long now = System.currentTimeMillis();
                    boolean reservationExpired = (existingEndTime != null && now >= existingEndTime);

                    if (sensorOccupied) {
                        showSlotUnavailableDialog("occupied by a vehicle");
                        resetConfirmButton();
                        return;
                    }

                    // Only block if reserved AND reservation hasn't expired
                    if (slotCurrentlyReserved && !reservationExpired) {
                        showSlotUnavailableDialog("already reserved");
                        resetConfirmButton();
                        return;
                    }

                    // Slot is free - go to payment
                    // PaymentActivity will write all data to slots/P1
                    goToPayment(plate, vehicle);
                })
                .addOnFailureListener(e -> {
                    // If can't check, assume available and go to payment
                    goToPayment(plate, vehicle);
                });
    }

    private void showSlotUnavailableDialog(String reason) {
        new MaterialAlertDialogBuilder(this)
                .setTitle("Slot Unavailable")
                .setMessage("Slot " + displaySlotId + " is currently " + reason + ".\n\nPlease try again later.")
                .setPositiveButton("OK", null)
                .show();
    }

    /**
     * Go to PaymentActivity - it will write ALL data to slots/P1
     * NO separate reservation document created
     */
    private void goToPayment(String plate, String vehicle) {
        double hours = (endTime.getTimeInMillis() - startTime.getTimeInMillis())
                / (1000.0 * 60 * 60);
        double amount = Math.ceil(hours) * RATE_PER_HOUR;

        Intent intent = new Intent(this, PaymentActivity.class);
        intent.putExtra("slotId", backendSlotId);
        intent.putExtra("displaySlotId", displaySlotId);
        intent.putExtra("plateNumber", plate);
        intent.putExtra("vehicleType", vehicle);
        intent.putExtra("parkingType", parkingType);
        intent.putExtra("startTime", startTime.getTimeInMillis());
        intent.putExtra("endTime", endTime.getTimeInMillis());
        intent.putExtra("amount", amount);
        startActivity(intent);

        resetConfirmButton();
    }

    private void resetConfirmButton() {
        btnConfirm.setEnabled(true);
        btnConfirm.setText("CONFIRM RESERVATION");
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }
}