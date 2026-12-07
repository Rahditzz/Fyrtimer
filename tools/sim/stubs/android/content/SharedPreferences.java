package android.content;

import java.util.Map;

/**
 * Stub af Androids SharedPreferences til JVM-simuleringen. Den gemmer i hukommelsen,
 * saa simuleringen kan koere appens egen kode uden en telefon.
 */
public interface SharedPreferences {

    Map<String, ?> getAll();

    String getString(String key, String defValue);

    int getInt(String key, int defValue);

    long getLong(String key, long defValue);

    float getFloat(String key, float defValue);

    boolean getBoolean(String key, boolean defValue);

    boolean contains(String key);
    java.util.Set<String> getStringSet(String key, java.util.Set<String> defValues);


    Editor edit();

    interface Editor {
        Editor putString(String key, String value);

        Editor putInt(String key, int value);

        Editor putLong(String key, long value);

        Editor putFloat(String key, float value);

        Editor putBoolean(String key, boolean value);
        Editor putStringSet(String key, java.util.Set<String> values);

        Editor remove(String key);

        Editor clear();

        boolean commit();

        void apply();
    }
}
