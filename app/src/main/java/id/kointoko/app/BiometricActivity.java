package id.kointoko.app;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.biometric.BiometricManager;
import androidx.biometric.BiometricPrompt;
import androidx.core.content.ContextCompat;

public class BiometricActivity extends AppCompatActivity {

    private BiometricPrompt biometricPrompt;
    private BiometricPrompt.PromptInfo promptInfo;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_biometric);

        Button btnUnlock = findViewById(R.id.btn_unlock);
        TextView tvError = findViewById(R.id.tv_bio_error);

        setupBiometric(tvError);

        // Auto-launch biometric on open
        showBiometric(tvError);

        btnUnlock.setOnClickListener(v -> showBiometric(tvError));
    }

    private void setupBiometric(TextView tvError) {
        biometricPrompt = new BiometricPrompt(this,
            ContextCompat.getMainExecutor(this),
            new BiometricPrompt.AuthenticationCallback() {
                @Override
                public void onAuthenticationSucceeded(@NonNull BiometricPrompt.AuthenticationResult result) {
                    super.onAuthenticationSucceeded(result);
                    openMain();
                }

                @Override
                public void onAuthenticationError(int errorCode, @NonNull CharSequence errString) {
                    super.onAuthenticationError(errorCode, errString);
                    if (errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON) {
                        // User klik "Gunakan PIN" → fallback ke device credentials
                        showDeviceCredential(tvError);
                    } else if (errorCode == BiometricPrompt.ERROR_NO_BIOMETRICS ||
                               errorCode == BiometricPrompt.ERROR_HW_NOT_PRESENT) {
                        // Tidak ada biometric → langsung masuk
                        openMain();
                    }
                }

                @Override
                public void onAuthenticationFailed() {
                    super.onAuthenticationFailed();
                    tvError.setVisibility(View.VISIBLE);
                    tvError.setText("Autentikasi gagal, coba lagi");
                }
            });

        promptInfo = new BiometricPrompt.PromptInfo.Builder()
            .setTitle("Verifikasi Identitas")
            .setSubtitle("Gunakan biometrik untuk membuka KoinToko")
            .setNegativeButtonText("Gunakan PIN")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
            .build();
    }

    private void showBiometric(TextView tvError) {
        tvError.setVisibility(View.GONE);
        BiometricManager bm = BiometricManager.from(this);
        int canAuth = bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG);
        if (canAuth == BiometricManager.BIOMETRIC_SUCCESS) {
            biometricPrompt.authenticate(promptInfo);
        } else {
            showDeviceCredential(tvError);
        }
    }

    private void showDeviceCredential(TextView tvError) {
        tvError.setVisibility(View.GONE);
        BiometricPrompt.PromptInfo pinPrompt = new BiometricPrompt.PromptInfo.Builder()
            .setTitle("Masukkan PIN / Password")
            .setSubtitle("Verifikasi untuk membuka KoinToko")
            .setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_STRONG |
                BiometricManager.Authenticators.DEVICE_CREDENTIAL)
            .build();
        biometricPrompt.authenticate(pinPrompt);
    }

    private void openMain() {
        Intent intent = new Intent(this, MainActivity.class);
        if (getIntent() != null && getIntent().getData() != null) {
            intent.setData(getIntent().getData());
        }
        startActivity(intent);
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        finish();
    }

    @Override
    public void onBackPressed() {
        // Prevent back to bypass lock
        finishAffinity();
    }
}
