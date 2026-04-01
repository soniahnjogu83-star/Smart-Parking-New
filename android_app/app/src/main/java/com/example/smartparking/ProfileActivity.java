package com.example.smartparking;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.Toast;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;

import com.google.android.material.textfield.TextInputEditText;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.UserProfileChangeRequest;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.SetOptions;

import java.util.HashMap;
import java.util.Map;

public class ProfileActivity extends AppCompatActivity {
    private ImageView ivCarPhoto;
    private TextInputEditText etName, etEmail, etPlateNumber;
    private AutoCompleteTextView actvCarType;
    private Button btnSave, btnPickPhoto;
    private FirebaseAuth auth;
    private FirebaseFirestore db;
    private Uri carPhotoUri = null;

    // Modern activity result launcher
    private final ActivityResultLauncher<Intent> imagePickerLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                    Uri selectedImage = result.getData().getData();
                    if (selectedImage != null) {
                        try {
                            // Take persistent URI permission
                            getContentResolver().takePersistableUriPermission(
                                    selectedImage,
                                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                            );
                            carPhotoUri = selectedImage;
                            ivCarPhoto.setImageURI(carPhotoUri);
                        } catch (SecurityException e) {
                            // Fallback without persistable permission
                            carPhotoUri = selectedImage;
                            ivCarPhoto.setImageURI(carPhotoUri);
                        }
                    }
                }
            }
    );

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_profile);

        auth = FirebaseAuth.getInstance();
        db = FirebaseFirestore.getInstance();

        initViews();
        setupToolbar();
        setupCarTypeDropdown();
        loadUserData();
        setupListeners();
    }

    private void initViews() {
        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);

        etName = findViewById(R.id.etName);
        etEmail = findViewById(R.id.etEmail);
        etPlateNumber = findViewById(R.id.etPlateNumber);
        actvCarType = findViewById(R.id.actvCarType);
        ivCarPhoto = findViewById(R.id.ivCarPhoto);
        btnSave = findViewById(R.id.btnSave);
        btnPickPhoto = findViewById(R.id.btnPickPhoto);
    }

    private void setupToolbar() {
        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setTitle("My Profile");
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }
        toolbar.setNavigationOnClickListener(v -> finish());
    }

    private void setupCarTypeDropdown() {
        String[] carTypes = {"Sedan", "SUV", "Truck", "Motorcycle", "Van", "Electric", "Hybrid", "Other"};
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_dropdown_item_1line, carTypes);
        actvCarType.setAdapter(adapter);
    }

    private void loadUserData() {
        if (auth.getCurrentUser() == null) {
            finish();
            return;
        }

        // Set email from Auth
        etEmail.setText(auth.getCurrentUser().getEmail());
        etEmail.setEnabled(false); // Email cannot be edited

        // Load from Firestore
        db.collection("users").document(auth.getCurrentUser().getUid())
                .get()
                .addOnSuccessListener(doc -> {
                    if (doc.exists()) {
                        String name = doc.getString("name");
                        String plate = doc.getString("plateNumber");
                        String carType = doc.getString("carType");
                        String photoUriString = doc.getString("carPhoto");

                        if (name != null) etName.setText(name);
                        if (plate != null) etPlateNumber.setText(plate);
                        if (carType != null) actvCarType.setText(carType, false);

                        if (photoUriString != null && !photoUriString.isEmpty()) {
                            try {
                                carPhotoUri = Uri.parse(photoUriString);
                                ivCarPhoto.setImageURI(carPhotoUri);
                            } catch (Exception e) {
                                ivCarPhoto.setImageResource(android.R.drawable.ic_menu_gallery);
                            }
                        }
                    } else {
                        // First time - use display name from Auth if available
                        String displayName = auth.getCurrentUser().getDisplayName();
                        if (displayName != null) etName.setText(displayName);
                    }
                })
                .addOnFailureListener(e -> {
                    Toast.makeText(this, "Failed to load profile", Toast.LENGTH_SHORT).show();
                });
    }

    private void setupListeners() {
        btnPickPhoto.setOnClickListener(v -> openImagePicker());

        btnSave.setOnClickListener(v -> saveProfile());
    }

    private void openImagePicker() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.setType("image/*");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        imagePickerLauncher.launch(intent);
    }

    private void saveProfile() {
        if (auth.getCurrentUser() == null) return;

        String name = etName.getText().toString().trim();
        String plate = etPlateNumber.getText().toString().trim();
        String type = actvCarType.getText().toString().trim();

        if (name.isEmpty()) {
            etName.setError("Name is required");
            return;
        }

        btnSave.setEnabled(false);

        // Update Firebase Auth display name
        UserProfileChangeRequest profileUpdates = new UserProfileChangeRequest.Builder()
                .setDisplayName(name)
                .build();

        auth.getCurrentUser().updateProfile(profileUpdates);

        // Save to Firestore
        Map<String, Object> userData = new HashMap<>();
        userData.put("name", name);
        userData.put("email", auth.getCurrentUser().getEmail());
        userData.put("plateNumber", plate);
        userData.put("carType", type);
        userData.put("carPhoto", carPhotoUri != null ? carPhotoUri.toString() : "");
        userData.put("updatedAt", System.currentTimeMillis());

        db.collection("users").document(auth.getCurrentUser().getUid())
                .set(userData, SetOptions.merge())
                .addOnSuccessListener(aVoid -> {
                    Toast.makeText(this, "Profile saved successfully!", Toast.LENGTH_SHORT).show();
                    btnSave.setEnabled(true);
                    finish();
                })
                .addOnFailureListener(e -> {
                    Toast.makeText(this, "Failed to save: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                    btnSave.setEnabled(true);
                });
    }
}