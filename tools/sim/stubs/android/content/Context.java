package android.content;

import java.io.File;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stub af Androids Context til JVM-simuleringen. Prefs ligger i hukommelsen, og
 * getFilesDir peger paa en mappe under tools/sim/build/tmp.
 *
 * Appen bruger kun getSharedPreferences og getFilesDir af Context, saa det er
 * det, der er lavet.
 */
public class Context {

    public static final int MODE_PRIVATE = 0;
    public static final int MODE_APPEND = 32768;

    private final File filesDir;
    private final Map<String, SharedPreferences> prefs = new HashMap<>();

    public Context(File filesDir) {
        this.filesDir = filesDir;
        if (!filesDir.exists() && !filesDir.mkdirs()) {
            throw new IllegalStateException("Kan ikke lave mappen " + filesDir);
        }
    }

    public File getFilesDir() {
        return filesDir;
    }

    public Context getApplicationContext() {
        return this;
    }

    public synchronized SharedPreferences getSharedPreferences(String name, int mode) {
        SharedPreferences found = prefs.get(name);
        if (found == null) {
            found = new MemoryPrefs();
            prefs.put(name, found);
        }
        return found;
    }

    /** Prefs i hukommelsen - samme semantik som Androids for de typer appen bruger. */
    private static final class MemoryPrefs implements SharedPreferences {

        private final Map<String, Object> values = new ConcurrentHashMap<>();

        @Override
        public Map<String, ?> getAll() {
            return new HashMap<>(values);
        }

        @Override
        public String getString(String key, String defValue) {
            Object value = values.get(key);
            return value instanceof String ? (String) value : defValue;
        }

        @Override
        public int getInt(String key, int defValue) {
            Object value = values.get(key);
            return value instanceof Number ? ((Number) value).intValue() : defValue;
        }

        @Override
        public long getLong(String key, long defValue) {
            Object value = values.get(key);
            return value instanceof Number ? ((Number) value).longValue() : defValue;
        }

        @Override
        public float getFloat(String key, float defValue) {
            Object value = values.get(key);
            return value instanceof Number ? ((Number) value).floatValue() : defValue;
        }

        @Override
        public boolean getBoolean(String key, boolean defValue) {
            Object value = values.get(key);
            return value instanceof Boolean ? (Boolean) value : defValue;
        }

        @Override
        public boolean contains(String key) {
            return values.containsKey(key);
        }

        @Override
        public java.util.Set<String> getStringSet(String key, java.util.Set<String> defValues) {
            Object value = values.get(key);
            if (value instanceof java.util.Set) {
                java.util.Set<String> out = new java.util.HashSet<>();
                for (Object one : (java.util.Set<?>) value) {
                    out.add(String.valueOf(one));
                }
                return out;
            }
            return defValues;
        }

        @Override
        public Editor edit() {
            return new MemoryEditor(values);
        }
    }

    /** Samler aendringer og skriver dem ved commit/apply, som Android goer. */
    private static final class MemoryEditor implements SharedPreferences.Editor {

        private final Map<String, Object> values;
        private final Map<String, Object> pending = new HashMap<>();
        private final java.util.Set<String> removed = new java.util.HashSet<>();
        private boolean cleared;

        MemoryEditor(Map<String, Object> values) {
            this.values = values;
        }

        @Override
        public SharedPreferences.Editor putString(String key, String value) {
            pending.put(key, value);
            return this;
        }

        @Override
        public SharedPreferences.Editor putInt(String key, int value) {
            pending.put(key, value);
            return this;
        }

        @Override
        public SharedPreferences.Editor putLong(String key, long value) {
            pending.put(key, value);
            return this;
        }

        @Override
        public SharedPreferences.Editor putFloat(String key, float value) {
            pending.put(key, value);
            return this;
        }

        @Override
        public SharedPreferences.Editor putBoolean(String key, boolean value) {
            pending.put(key, value);
            return this;
        }

        @Override
        public SharedPreferences.Editor putStringSet(String key, java.util.Set<String> values) {
            pending.put(key, values == null
                    ? new java.util.HashSet<>() : new java.util.HashSet<>(values));
            return this;
        }

        @Override
        public SharedPreferences.Editor remove(String key) {
            removed.add(key);
            return this;
        }

        @Override
        public SharedPreferences.Editor clear() {
            cleared = true;
            return this;
        }

        @Override
        public boolean commit() {
            apply();
            return true;
        }

        @Override
        public void apply() {
            if (cleared) {
                values.clear();
            }
            for (String key : removed) {
                values.remove(key);
            }
            values.putAll(pending);
            pending.clear();
            removed.clear();
            cleared = false;
        }
    }
}
