package com.example.smartparking;

import android.app.DatePickerDialog;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.QueryDocumentSnapshot;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

public class FindParkingActivity extends AppCompatActivity {
    private FirebaseFirestore db;
    private TextView tvFreeCount, tvVipCount;
    private MaterialButton btnSelectSearchDate;
    private RecyclerView rvSlots;
    private Calendar searchDate = Calendar.getInstance();
    private SimpleDateFormat dateFormat = new SimpleDateFormat("dd MMM yyyy", Locale.getDefault());
    private List<ParkingSlot> allSlots = new ArrayList<>();
    private SlotAdapter adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_find_parking);

        db = FirebaseFirestore.getInstance();

        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        toolbar.setNavigationOnClickListener(v -> finish());

        tvFreeCount = findViewById(R.id.tvFreeCount);
        tvVipCount = findViewById(R.id.tvVipCount);
        btnSelectSearchDate = findViewById(R.id.btnSelectSearchDate);
        rvSlots = findViewById(R.id.rvSlots);

        rvSlots.setLayoutManager(new LinearLayoutManager(this));
        
        initializeSlots();
        
        adapter = new SlotAdapter(allSlots);
        rvSlots.setAdapter(adapter);

        btnSelectSearchDate.setOnClickListener(v -> showDatePicker());
        btnSelectSearchDate.setText("Date: " + dateFormat.format(searchDate.getTime()));
        
        loadAvailabilityAndHardwareStatus();
    }

    private void initializeSlots() {
        allSlots.clear();
        allSlots.add(new ParkingSlot("A01", "FREE"));
        allSlots.add(new ParkingSlot("A02", "FREE"));
        allSlots.add(new ParkingSlot("A03", "FREE"));
        allSlots.add(new ParkingSlot("A04", "FREE"));
        allSlots.add(new ParkingSlot("V01", "VIP"));
        allSlots.add(new ParkingSlot("V02", "VIP"));
    }

    private void showDatePicker() {
        new DatePickerDialog(this, (view, year, month, dayOfMonth) -> {
            searchDate.set(year, month, dayOfMonth);
            btnSelectSearchDate.setText("Date: " + dateFormat.format(searchDate.getTime()));
            loadAvailabilityAndHardwareStatus();
        }, searchDate.get(Calendar.YEAR), searchDate.get(Calendar.MONTH), searchDate.get(Calendar.DAY_OF_MONTH)).show();
    }

    private void loadAvailabilityAndHardwareStatus() {
        Calendar startOfDay = (Calendar) searchDate.clone();
        startOfDay.set(Calendar.HOUR_OF_DAY, 0);
        startOfDay.set(Calendar.MINUTE, 0);
        startOfDay.set(Calendar.SECOND, 0);
        
        Calendar endOfDay = (Calendar) searchDate.clone();
        endOfDay.set(Calendar.HOUR_OF_DAY, 23);
        endOfDay.set(Calendar.MINUTE, 59);
        endOfDay.set(Calendar.SECOND, 59);

        for (ParkingSlot slot : allSlots) {
            slot.bookedTimes.clear();
        }

        db.collection("reservations")
            .get()
            .addOnSuccessListener(queryDocumentSnapshots -> {
                for (QueryDocumentSnapshot doc : queryDocumentSnapshots) {
                    Long start = doc.getLong("startTime");
                    Long end = doc.getLong("endTime");
                    String slotId = doc.getString("slotId");
                    String type = doc.getString("parkingType");
                    String status = doc.getString("status");

                    if (start == null || end == null || "Cancelled".equals(status)) continue;

                    if (start < endOfDay.getTimeInMillis() && end > startOfDay.getTimeInMillis()) {
                        if (slotId != null) {
                            for (ParkingSlot slot : allSlots) {
                                if (slot.name.equalsIgnoreCase(slotId)) {
                                    slot.bookedTimes.add(new TimeRange(start, end));
                                }
                            }
                        } else {
                            for (ParkingSlot slot : allSlots) {
                                if (slot.type.equalsIgnoreCase(type)) {
                                    slot.bookedTimes.add(new TimeRange(start, end));
                                    break; 
                                }
                            }
                        }
                    }
                }
                fetchHardwareStatus();
            });
    }

    private void fetchHardwareStatus() {
        db.collection("slots").get()
            .addOnSuccessListener(queryDocumentSnapshots -> {
                for (QueryDocumentSnapshot doc : queryDocumentSnapshots) {
                    String sId = doc.getId();
                    Boolean occupied = doc.getBoolean("occupied");
                    if (occupied != null) {
                        for (ParkingSlot slot : allSlots) {
                            if (slot.name.equalsIgnoreCase(sId)) {
                                slot.isCurrentlyOccupiedByHardware = occupied;
                            }
                        }
                    }
                }
                updateCounters();
                adapter.notifyDataSetChanged();
            });
    }

    private void updateCounters() {
        int freeAvail = 0;
        int vipAvail = 0;
        for (ParkingSlot slot : allSlots) {
            if (slot.bookedTimes.isEmpty()) {
                if (slot.type.equals("FREE")) freeAvail++;
                else vipAvail++;
            }
        }
        tvFreeCount.setText(String.valueOf(freeAvail));
        tvVipCount.setText(String.valueOf(vipAvail));
    }

    static class ParkingSlot {
        String name;
        String type;
        boolean isCurrentlyOccupiedByHardware = false;
        List<TimeRange> bookedTimes = new ArrayList<>();
        ParkingSlot(String name, String type) { 
            this.name = name; this.type = type;
        }
    }

    static class TimeRange {
        long start, end;
        TimeRange(long s, long e) { start = s; end = e; }
    }

    class SlotAdapter extends RecyclerView.Adapter<SlotAdapter.ViewHolder> {
        private List<ParkingSlot> slots;
        SlotAdapter(List<ParkingSlot> slots) { this.slots = slots; }

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new ViewHolder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_available_slot, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            ParkingSlot slot = slots.get(position);
            holder.tvSlotName.setText("Parking Slot #" + slot.name);
            holder.tvSlotType.setText(slot.type);
            
            if (slot.isCurrentlyOccupiedByHardware) {
                holder.tvHardwareStatus.setVisibility(View.VISIBLE);
                holder.tvHardwareStatus.setText("LIVE: Car currently parked here (Sensor)");
                holder.tvHardwareStatus.setTextColor(ContextCompat.getColor(FindParkingActivity.this, android.R.color.holo_red_dark));
            } else {
                holder.tvHardwareStatus.setVisibility(View.VISIBLE);
                holder.tvHardwareStatus.setText("LIVE: Slot is empty (Sensor)");
                holder.tvHardwareStatus.setTextColor(ContextCompat.getColor(FindParkingActivity.this, R.color.green));
            }

            if (slot.bookedTimes.isEmpty()) {
                holder.tvAvailableTimes.setText("DB Status: No bookings today");
                holder.tvAvailableTimes.setTextColor(ContextCompat.getColor(FindParkingActivity.this, R.color.green));
                holder.vIndicator.setBackgroundResource(R.drawable.circle_green);
            } else {
                StringBuilder sb = new StringBuilder("Reserved:\n");
                SimpleDateFormat tf = new SimpleDateFormat("HH:mm", Locale.getDefault());
                for (TimeRange tr : slot.bookedTimes) {
                    sb.append("• ").append(tf.format(tr.start)).append(" - ").append(tf.format(tr.end)).append("\n");
                }
                holder.tvAvailableTimes.setText(sb.toString());
                holder.tvAvailableTimes.setTextColor(ContextCompat.getColor(FindParkingActivity.this, R.color.text_secondary));
                holder.vIndicator.setBackgroundResource(R.drawable.circle_yellow);
            }

            holder.btnBookNow.setOnClickListener(v -> {
                Intent intent = new Intent(FindParkingActivity.this, ReservationActivity.class);
                intent.putExtra("predefinedType", slot.type);
                intent.putExtra("slotId", slot.name);
                startActivity(intent);
            });

            holder.btnNavigate.setOnClickListener(v -> {
                // Navigate to Indoor Guidance instead of Google Maps
                Intent intent = new Intent(FindParkingActivity.this, ParkingGuidanceActivity.class);
                intent.putExtra("slotId", slot.name);
                startActivity(intent);
            });
        }

        @Override
        public int getItemCount() { return slots.size(); }

        class ViewHolder extends RecyclerView.ViewHolder {
            TextView tvSlotName, tvSlotType, tvAvailableTimes, tvHardwareStatus;
            View vIndicator;
            MaterialButton btnBookNow, btnNavigate;
            ViewHolder(View v) {
                super(v);
                tvSlotName = v.findViewById(R.id.tvSlotName);
                tvHardwareStatus = v.findViewById(R.id.tvHardwareStatus);
                tvSlotType = v.findViewById(R.id.tvSlotType);
                tvAvailableTimes = v.findViewById(R.id.tvAvailableTimes);
                vIndicator = v.findViewById(R.id.vStatusIndicator);
                btnBookNow = v.findViewById(R.id.btnBookNow);
                btnNavigate = v.findViewById(R.id.btnNavigate);
            }
        }
    }
}