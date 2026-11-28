package dk.fyrtimer.app;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Krypterer hemmeligheder med en AES-noegle, der kun findes i telefonens
 * Keystore. En kopi af SharedPreferences indeholder derfor kun chiffertekst,
 * og den kan hverken laeses eller flyttes til en anden telefon.
 */
final class Secret {

    private static final String PREFIX = "gcm1:";
    private static final String KEYSTORE = "AndroidKeyStore";
    private static final String ALIAS = "fyrtimer-secret";
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;

    private Secret() {
    }

    /** Om vaerdien allerede er krypteret af os (ellers er den fra en aeldre version). */
    static boolean isEncrypted(String value) {
        return value != null && value.startsWith(PREFIX);
    }

    private static SecretKey key() throws Exception {
        KeyStore store = KeyStore.getInstance(KEYSTORE);
        store.load(null);
        if (!store.containsAlias(ALIAS)) {
            KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE);
            generator.init(new KeyGenParameterSpec.Builder(ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build());
            generator.generateKey();
        }
        return (SecretKey) store.getKey(ALIAS, null);
    }

    /** Krypterer teksten, eller returnerer null hvis telefonen ikke kan. */
    static String encrypt(String plain) {
        if (plain == null || plain.isEmpty()) {
            return "";
        }
        try {
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, key());
            byte[] iv = cipher.getIV();
            byte[] data = cipher.doFinal(plain.getBytes("UTF-8"));
            byte[] both = new byte[iv.length + data.length];
            System.arraycopy(iv, 0, both, 0, iv.length);
            System.arraycopy(data, 0, both, iv.length, data.length);
            return PREFIX + Base64.encodeToString(both, Base64.NO_WRAP);
        } catch (Exception exc) {
            return null;
        }
    }

    /** Dekrypterer en vaerdi fra os, eller returnerer null hvis noeglen er vaek. */
    static String decrypt(String stored) {
        if (stored == null || stored.isEmpty()) {
            return "";
        }
        if (!isEncrypted(stored)) {
            return null;
        }
        try {
            byte[] both = Base64.decode(stored.substring(PREFIX.length()), Base64.NO_WRAP);
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, key(),
                    new GCMParameterSpec(TAG_BITS, both, 0, IV_BYTES));
            return new String(cipher.doFinal(both, IV_BYTES, both.length - IV_BYTES), "UTF-8");
        } catch (Exception exc) {
            return null;
        }
    }
}
