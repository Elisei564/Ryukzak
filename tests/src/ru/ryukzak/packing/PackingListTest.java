package ru.ryukzak.packing;

import android.content.Context;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

public final class PackingListTest {
    interface TestCase {
        void run(Context context) throws Exception;
    }

    private static Path root;
    private static int passed;

    public static void main(String[] args) throws Exception {
        root = Paths.get(args[0]);
        test("Чистая установка", ctx -> {
            PackingList list = PackingList.load(ctx);
            equal(null, list.loadError());
            List<String> categories = new ArrayList<>();
            for (PackingList.Item item : list.items()) {
                equal(false, item.packed);
                categories.add(item.category);
            }
            equal(Arrays.asList("Одежда", "Техника", "Документы", "Другое"), categories);
        });
        test("Добавление и нормализация пробелов", ctx -> {
            PackingList list = PackingList.load(ctx);
            equal(null, list.add("  Пляжное\t\u00a0полотенце   ", "Одежда"));
            PackingList.Item newItem = list.items().get(4);
            equal("Пляжное полотенце", newItem.name);
            equal("Одежда", newItem.category);
            equal(false, newItem.packed);
        });
        test("Отказ при пустом названии", ctx -> {
            PackingList list = PackingList.load(ctx);
            for (String name : new String[]{null, "", " \t\n\u00a0"}) {
                equal("Введите название вещи.", list.add(name, "Другое"));
            }
            equal(4, list.items().size());
        });
        test("Отказ при дубликате в любой категории", ctx -> {
            PackingList list = PackingList.load(ctx);
            equal("Такая вещь уже есть в списке.", list.add("  бУТЫЛКА  для ВОДЫ  ", "Техника"));
            equal(4, list.items().size());
        });
        test("Ограничение в 60 символов Unicode", ctx -> {
            PackingList list = PackingList.load(ctx);
            StringBuilder name = new StringBuilder();
            for (int i = 0; i < 60; i++) name.appendCodePoint(0x1f392);
            equal(null, list.add(name.toString(), "Другое"));
            equal("Название должно содержать не больше 60 символов.", list.add(name + "а", "Другое"));
            equal(5, list.items().size());
        });
        test("Проверка категории", ctx -> {
            PackingList list = PackingList.load(ctx);
            for (String category : new String[]{null, "", "Еда"}) {
                equal("Выберите категорию вещи.", list.add("Яблоко", category));
            }
            equal(4, list.items().size());
        });
        test("Полный сценарий с перезапуском", ctx -> {
            PackingList list = PackingList.load(ctx);
            equal(null, list.add("Наушники", "Техника"));
            String id = list.items().get(4).id;
            equal(null, list.toggle(id));
            PackingList reopened = PackingList.load(ctx);
            PackingList.Item saved = reopened.items().get(4);
            equal(id, saved.id);
            equal("Наушники", saved.name);
            equal("Техника", saved.category);
            equal(true, saved.packed);
            equal(null, reopened.toggle(id));
            equal(false, PackingList.load(ctx).items().get(4).packed);
        });
        test("Неизвестный идентификатор", ctx -> {
            PackingList list = PackingList.load(ctx);
            equal("Вещь не найдена в списке.", list.toggle("missing"));
            equal("Вещь не найдена в списке.", list.toggle(null));
            equal("Вещь не найдена в списке.", list.remove("missing"));
            equal(4, list.items().size());
        });
        test("Удаление всех вещей сохраняет пустой список", ctx -> {
            PackingList list = PackingList.load(ctx);
            for (PackingList.Item item : list.items()) {
                equal(null, list.remove(item.id));
            }
            equal(0, list.items().size());
            PackingList reopened = PackingList.load(ctx);
            equal(null, reopened.loadError());
            equal(0, reopened.items().size());
            equal(null, reopened.add("Зонт", "Другое"));
            equal(1, PackingList.load(ctx).items().size());
        });
        test("Неизменяемый снимок", ctx -> {
            PackingList list = PackingList.load(ctx);
            List<PackingList.Item> snapshot = list.items();
            try {
                snapshot.clear();
                throw new AssertionError("Снимок допускает изменения");
            } catch (UnsupportedOperationException expected) {
                // The caller cannot edit the backing list.
            }
            equal(null, list.toggle(snapshot.get(0).id));
            equal(false, snapshot.get(0).packed);
            equal(true, list.items().get(0).packed);
        });
        test("Два экземпляра сохраняют обе правки", ctx -> {
            PackingList first = PackingList.load(ctx);
            PackingList second = PackingList.load(ctx);
            equal(null, first.add("Шарф", "Одежда"));
            equal(null, second.add("Зонт", "Другое"));
            equal("Шарф", second.items().get(4).name);
            equal("Зонт", second.items().get(5).name);
            equal(6, PackingList.load(ctx).items().size());
        });
        test("Ошибка записи допускает повторную попытку", ctx -> {
            PackingList list = PackingList.load(ctx);
            Path location = ctx.getFilesDir().toPath();
            Files.delete(location);
            Files.createFile(location); // A regular file cannot hold the new temporary file.
            String error = "Не удалось сохранить изменения. Попробуйте ещё раз.";
            equal(error, list.add("Зонт", "Другое"));
            equal(error, list.toggle(list.items().get(0).id));
            equal(error, list.remove(list.items().get(0).id));
            equal(4, list.items().size());
            equal(false, list.items().get(0).packed);
            Files.delete(location);
            Files.createDirectory(location);
            equal(null, list.add("Зонт", "Другое"));
            equal(5, PackingList.load(ctx).items().size());
        });
        test("Повреждённое сохранение не перезаписывается", ctx -> {
            PackingList list = PackingList.load(ctx);
            equal(null, list.add("Зонт", "Другое"));
            Path file = ctx.getFilesDir().toPath().resolve("packing-list.bin");
            byte[] damaged = {0, 0, 0, 1, 0, 0, 0, 1};
            Files.write(file, damaged);
            PackingList reopened = PackingList.load(ctx);
            equal("Не удалось прочитать список вещей.", reopened.loadError());
            equal(0, reopened.items().size());
            equal(reopened.loadError(), reopened.add("Чехол", "Техника"));
            equal(true, Arrays.equals(damaged, Files.readAllBytes(file)));
        });
        System.out.println("Пройдено тестов: " + passed);
    }

    private static void test(String title, TestCase testCase) throws Exception {
        File directory = Files.createTempDirectory(root, "case-").toFile();
        Context context = new Context() {
            @Override
            public File getFilesDir() {
                return directory;
            }
        };
        testCase.run(context);
        passed++;
        System.out.println("✓ " + title);
    }

    private static void equal(Object expected, Object actual) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError("Ожидалось «" + expected + "», получено «" + actual + "»");
        }
    }
}
