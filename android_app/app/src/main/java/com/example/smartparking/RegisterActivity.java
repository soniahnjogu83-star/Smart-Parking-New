package com.example.smartparking;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthUserCollisionException;
import com.google.firebase.auth.FirebaseAuthWeakPasswordException;
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException;
import com.google.firebase.firestore.FirebaseFirestore;

import java.util.HashMap;
import java.util.Map;

public class RegisterActivity extends AppCompatActivity {
    private FirebaseAuth mAuth;
    private FirebaseFirestore db;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_register);
        
        mAuth = FirebaseAuth.getInstance();
        db = FirebaseFirestore.getInstance();

        EditText emailf = findViewById(R.id.etRegUsername);
        EditText passf = findViewById(R.id.etRegPassword);
        EditText namef = findViewById(R.id.etRegName);
        EditText confirmEmailf = findViewById(R.id.etRegEmail);
        Button createBtn = findViewById(R.id.btnRegisterSubmit);
        Button goToLoginBtn = findViewById(R.id.btnGoToLogin);

        createBtn.setOnClickListener(v -> {
            String email = emailf.getText().toString().trim();
            String password = passf.getText().toString().trim();
            String name = namef.getText().toString().trim();
            String confirmEmail = confirmEmailf.getText().toString().trim();
            
            if (email.isEmpty() || password.isEmpty() || name.isEmpty() || confirmEmail.isEmpty()) {
                Toast.makeText(this, "All fields required", Toast.LENGTH_SHORT).show();
                return;
            }
            
            if (!email.equals(confirmEmail)) {
                Toast.makeText(this, "Emails do not match", Toast.LENGTH_SHORT).show();
                return;
            }
            
            mAuth.createUserWithEmailAndPassword(email, password)
                    .addOnCompleteListener(task -> {
                        if (task.isSuccessful()) {
                            // Save user data to Firestore
                            Map<String, Object> user = new HashMap<>();
                            user.put("name", name);
                            user.put("email", email);
                            user.put("carPhoto", "");
                            user.put("piIp", "");

                            db.collection("users").document(mAuth.getCurrentUser().getUid())
                                .set(user)
                                .addOnSuccessListener(aVoid -> {
                                    Toast.makeText(this, "Account created successfully!", Toast.LENGTH_SHORT).show();
                                    startActivity(new Intent(this, LoginActivity.class));
                                    finish();
                                })
                                .addOnFailureListener(e -> {
                                    Toast.makeText(this, "Account created but failed to save profile", Toast.LENGTH_SHORT).show();
                                    startActivity(new Intent(this, LoginActivity.class));
                                    finish();
                                });
                        } else {
                            String errorMessage = "Registration failed";
                            if (task.getException() != null) {
                                Exception e = task.getException();
                                if (e instanceof FirebaseAuthWeakPasswordException) {
                                    errorMessage = "Password is too weak. Please choose a stronger password.";
                                } else if (e instanceof FirebaseAuthInvalidCredentialsException) {
                                    errorMessage = "Invalid email format. Please enter a valid email address.";
                                } else if (e instanceof FirebaseAuthUserCollisionException) {
                                    errorMessage = "An account with this email already exists.";
                                } else {
                                    errorMessage = "Registration failed: " + e.getMessage();
                                }
                            }
                            Toast.makeText(this, errorMessage, Toast.LENGTH_LONG).show();
                        }
                    });
        });

        goToLoginBtn.setOnClickListener(v -> {
            startActivity(new Intent(this, LoginActivity.class));
            finish();
        });
    }
}
