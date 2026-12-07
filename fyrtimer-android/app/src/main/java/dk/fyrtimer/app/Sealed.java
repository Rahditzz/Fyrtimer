package dk.fyrtimer.app;

import android.util.Base64;

import java.security.SecureRandom;
import java.util.Arrays;

import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * 5.62: pakker hemmeligheder ind med et kodeord, brugeren selv vælger.
 *
 * Telefonens Keystore-noegle (se {@link Secret}) kan ikke flyttes, saa en
 * backup kan ikke baere login-oplysningerne i den form. Her udledes noeglen i
 * stedet fra kodeordet med PBKDF2 og et tilfaeldigt salt, og selve teksten
 * krypteres med AES-GCM, saa en aendret eller forkert fil afvises af sig selv
 * i stedet for at give volapyk.
 *
 * Format: "pbe1:" + base64(salt | iv | chiffertekst). Alt ligger i strengen,
 * saa der er intet at holde styr paa ved siden af.
 */
final class Sealed {

    private static final String PREFIX = "pbe1:";
    /** Hojt nok til at et kodeord ikke kan gaettes fra filen, lavt nok til et sekund. */
    private static final int ITERATIONS = 200000;
    private static final int SALT_BYTES = 16;
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final int KEY_BITS = 256;
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";

    private Sealed() {
    }

    /** Pakker teksten. Returnerer null, hvis kodeordet mangler, eller telefonen ikke kan. */
    static String seal(String passphrase, String plain) {
        if (passphrase == null || passphrase.trim().isEmpty() || plain == null) {
            return null;
        }
        try {
            SecureRandom random = new SecureRandom();
            byte[] salt = new byte[SALT_BYTES];
            random.nextBytes(salt);
            byte[] iv = new byte[IV_BYTES];
            random.nextBytes(iv);
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, key(passphrase, salt),
                    new GCMParameterSpec(TAG_BITS, iv));
            byte[] data = cipher.doFinal(plain.getBytes("UTF-8"));
            byte[] all = new byte[salt.length + iv.length + data.length];
            System.arraycopy(salt, 0, all, 0, salt.length);
            System.arraycopy(iv, 0, all, salt.length, iv.length);
            System.arraycopy(data, 0, all, salt.length + iv.length, data.length);
            return PREFIX + Base64.encodeToString(all, Base64.NO_WRAP);
        } catch (Exception exc) {
            return null;
        }
    }

    /**
     * Aabner en pakket tekst. Kaster en undtagelse ved forkert kodeord eller
     * oedelagt fil - GCM kan ikke dekryptere noget, den ikke kan verificere.
     */
    static String open(String passphrase, String sealed) throws Exception {
        if (sealed == null || !sealed.startsWith(PREFIX)) {
            throw new IllegalArgumentException("ukendt format");
        }
        byte[] all = Base64.decode(sealed.substring(PREFIX.length()), Base64.NO_WRAP);
        if (all.length <= SALT_BYTES + IV_BYTES) {
            throw new IllegalArgumentException("for kort");
        }
        byte[] salt = Arrays.copyOfRange(all, 0, SALT_BYTES);
        byte[] iv = Arrays.copyOfRange(all, SALT_BYTES, SALT_BYTES + IV_BYTES);
        Cipher cipher = Cipher.getInstance(TRANSFORMATION);
        cipher.init(Cipher.DECRYPT_MODE, key(passphrase, salt),
                new GCMParameterSpec(TAG_BITS, iv));
        return new String(cipher.doFinal(all, SALT_BYTES + IV_BYTES,
                all.length - SALT_BYTES - IV_BYTES), "UTF-8");
    }

    private static SecretKeySpec key(String passphrase, byte[] salt) throws Exception {
        // Trimmer: et mellemrum fra autoudfyldning må ikke give «forkert kodeord».
        PBEKeySpec spec = new PBEKeySpec(passphrase.trim().toCharArray(), salt,
                ITERATIONS, KEY_BITS);
        try {
            byte[] raw = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1")
                    .generateSecret(spec).getEncoded();
            return new SecretKeySpec(raw, "AES");
        } finally {
            spec.clearPassword();
        }
    }
}
