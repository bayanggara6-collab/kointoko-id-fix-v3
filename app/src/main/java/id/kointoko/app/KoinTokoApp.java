package id.kointoko.app;

import android.app.Application;
import android.content.SharedPreferences;
import androidx.multidex.MultiDexApplication;

public class KoinTokoApp extends MultiDexApplication {

    public static final String PREFS = "kointoko_prefs";
    public static final String KEY_TRANSACTION_COUNT = "tx_count";
    public static final String KEY_BIOMETRIC_ENABLED = "biometric_enabled";
    public static final String KEY_DARK_MODE = "dark_mode";

    private static KoinTokoApp instance;

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
    }

    public static KoinTokoApp getInstance() {
        return instance;
    }

    public SharedPreferences getPrefs() {
        return getSharedPreferences(PREFS, MODE_PRIVATE);
    }

    public int getTransactionCount() {
        return getPrefs().getInt(KEY_TRANSACTION_COUNT, 0);
    }

    public void incrementTransactionCount() {
        int count = getTransactionCount() + 1;
        getPrefs().edit().putInt(KEY_TRANSACTION_COUNT, count).apply();
    }

    public boolean isBiometricEnabled() {
        return getPrefs().getBoolean(KEY_BIOMETRIC_ENABLED, false);
    }

    public void setBiometricEnabled(boolean enabled) {
        getPrefs().edit().putBoolean(KEY_BIOMETRIC_ENABLED, enabled).apply();
    }
}
