package com.example.smartparking;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException;
import com.google.firebase.auth.FirebaseAuthInvalidUserException;

public class LoginActivity extends AppCompatActivity {
    private FirebaseAuth mAuth;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_login);
        
        mAuth = FirebaseAuth.getInstance();

        EditText emailf = findViewById(R.id.etUsername);
        EditText passf = findViewById(R.id.etPassword);
        Button loginBtn = findViewById(R.id.btnLoginSubmit);
        Button goToRegisterBtn = findViewById(R.id.btnGoToRegister);

        loginBtn.setOnClickListener(v -> {
            String email = emailf.getText().toString().trim();
            String password = passf.getText().toString().trim();
            
            if (email.isEmpty() || password.isEmpty()) {
                Toast.makeText(this, "Email and password required", Toast.LENGTH_SHORT).show();
                return;
            }
            
            mAuth.signInWithEmailAndPassword(email, password)
                    .addOnCompleteListener(task -> {
                        if (task.isSuccessful()) {
                            startActivity(new Intent(this, DashboardActivity.class));
                            finish();
                        } else {
                            String errorMessage = "Login failed";
                            if (task.getException() != null) {
                                Exception e = task.getException();
                                if (e instanceof FirebaseAuthInvalidUserException) {
                                    errorMessage = "No account found with this email. Please register first.";
                                } else if (e instanceof FirebaseAuthInvalidCredentialsException) {
                                    errorMessage = "Invalid email or password. Please check your credentials.";
                                } else {
                                    errorMessage = "Login failed: " + e.getMessage();
                                }
                            }
                            Toast.makeText(this, errorMessage, Toast.LENGTH_LONG).show();
                        }
                    });
        });

        goToRegisterBtn.setOnClickListener(v -> {
            startActivity(new Intent(this, RegisterActivity.class));
            finish();
        });
    }
}
