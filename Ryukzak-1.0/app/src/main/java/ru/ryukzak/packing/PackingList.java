package ru.ryukzak.packing;

import android.content.Context;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** The current packing list and its versioned file in the app's private directory. */
public final class PackingList {
    public static final class Item {
        public final String id;
        public final String name;
        public final String category;
        public final boolean packed;

        private Item(String id, String name, String category, boolean packed) {
            this.id = id;
            this.name = name;
            this.category = category;
            this.packed = packed;
        }
    }

    private static final List<String> CATEGORIES =
            Arrays.asList("Одежда", "Техника", "Документы", "Другое");
    private static final String READ_ERROR = "Не удалось прочитать список вещей.";
    private static final String WRITE_ERROR = "Не удалось сохранить изменения. Попробуйте ещё раз.";
    private static final int FILE_VERSION = 1;
    private static final int NAME_LIMIT = 60;
    private static final Object FILE_LOCK = new Object();

    private final File file;
    private List<Item> entries = Collections.emptyList();
    private String loadError;

    private PackingList(File file) {
        this.file = file;
    }

    public static PackingList load(Context context) {
        PackingList list = new PackingList(new File(context.getFilesDir(), "packing-list.bin"));
        synchronized (FILE_LOCK) {
            list.refresh();
        }
        return list;
    }

    public String loadError() {
        synchronized (FILE_LOCK) {
            return loadError;
        }
    }

    public List<Item> items() {
        synchronized (FILE_LOCK) {
            return Collections.unmodifiableList(new ArrayList<>(entries));
        }
    }

    public String add(String name, String category) {
        String cleaned = cleanName(name);
        if (cleaned.isEmpty()) return "Введите название вещи.";
        if (cleaned.codePointCount(0, cleaned.length()) > NAME_LIMIT) {
            return "Название должно содержать не больше 60 символов.";
        }
        if (!CATEGORIES.contains(category)) return "Выберите категорию вещи.";

        synchronized (FILE_LOCK) {
            if (!refresh()) return loadError;
            for (Item entry : entries) {
                if (entry.name.equalsIgnoreCase(cleaned)) return "Такая вещь уже есть в списке.";
            }
            List<Item> updated = new ArrayList<>(entries);
            updated.add(new Item(UUID.randomUUID().toString(), cleaned, category, false));
            return save(updated);
        }
    }

    public String toggle(String id) {
        synchronized (FILE_LOCK) {
            if (!refresh()) return loadError;
            List<Item> updated = new ArrayList<>(entries);
            for (int i = 0; i < updated.size(); i++) {
                Item entry = updated.get(i);
                if (entry.id.equals(id)) {
                    updated.set(i, new Item(entry.id, entry.name, entry.category, !entry.packed));
                    return save(updated);
                }
            }
            return "Вещь не найдена в списке.";
        }
    }

    public String remove(String id) {
        synchronized (FILE_LOCK) {
            if (!refresh()) return loadError;
            List<Item> updated = new ArrayList<>(entries);
            if (!updated.removeIf(item -> item.id.equals(id))) return "Вещь не найдена в списке.";
            return save(updated);
        }
    }

    private static String cleanName(String name) {
        if (name == null) return "";
        StringBuilder cleaned = new StringBuilder();
        boolean space = false;
        for (int i = 0; i < name.length();) {
            int symbol = name.codePointAt(i);
            i += Character.charCount(symbol);
            if (Character.isWhitespace(symbol) || Character.isSpaceChar(symbol)) {
                space = cleaned.length() > 0;
            } else {
                if (space) cleaned.append(' ');
                cleaned.appendCodePoint(symbol);
                space = false;
            }
        }
        return cleaned.toString();
    }

    // Reload before each mutation so two activity instances cannot replace each other's changes.
    private boolean refresh() {
        try {
            entries = file.exists() ? read() : Arrays.asList(
                    new Item("demo-shirt", "Футболка", "Одежда", false),
                    new Item("demo-charger", "Зарядка", "Техника", false),
                    new Item("demo-passport", "Паспорт", "Документы", false),
                    new Item("demo-bottle", "Бутылка для воды", "Другое", false));
            loadError = null;
            return true;
        } catch (IOException | SecurityException ex) {
            loadError = READ_ERROR;
            return false;
        }
    }

    private List<Item> read() throws IOException {
        try (DataInputStream in = new DataInputStream(new FileInputStream(file))) {
            if (in.readInt() != FILE_VERSION) throw new IOException("Unknown list format");
            int count = in.readInt();
            if (count < 0 || count > file.length()) throw new IOException("Invalid entry count");
            List<Item> result = new ArrayList<>();
            Set<String> ids = new HashSet<>();
            for (int i = 0; i < count; i++) {
                String id = in.readUTF();
                String name = in.readUTF();
                String category = in.readUTF();
                int flag = in.readUnsignedByte();
                if (id.isEmpty() || !ids.add(id) || name.isEmpty() || !CATEGORIES.contains(category)
                        || flag > 1) throw new IOException("Invalid item");
                result.add(new Item(id, name, category, flag == 1));
            }
            if (in.read() != -1) throw new IOException("Unexpected data after entries");
            return result;
        }
    }

    private String save(List<Item> updated) {
        File temp = null;
        try {
            temp = File.createTempFile("packing-", ".tmp", file.getParentFile());
            try (FileOutputStream stream = new FileOutputStream(temp);
                 DataOutputStream out = new DataOutputStream(stream)) {
                out.writeInt(FILE_VERSION);
                out.writeInt(updated.size());
                for (Item item : updated) {
                    out.writeUTF(item.id);
                    out.writeUTF(item.name);
                    out.writeUTF(item.category);
                    out.writeBoolean(item.packed);
                }
                out.flush();
                stream.getFD().sync();
            }
            // Same-directory rename replaces the old file atomically on Android.
            if (!temp.renameTo(file)) return WRITE_ERROR;
            entries = updated;
            return null;
        } catch (IOException | SecurityException ex) {
            return WRITE_ERROR;
        } finally {
            if (temp != null && temp.exists()) temp.delete();
        }
    }
}
