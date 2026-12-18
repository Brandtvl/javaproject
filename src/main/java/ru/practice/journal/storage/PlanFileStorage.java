package ru.practice.journal.storage;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

// Файлы тематических планов, которые хранятся на сервере в обычной папке.
//
// Валентина один раз загружает PDF ("Комплект РП ...") через сайт, они лежат в папке
// и используются для всех журналов. Пришли новые планы — загружает файл с тем же именем
// (старый заменится) или удаляет ненужный.
// Папка не внутри jar, поэтому файлы не пропадают после перезапуска сервиса.
public class PlanFileStorage {

    // Один файл в папке: имя и размер в байтах (для списка на сайте)
    public record PlanFile(String name, long size) {
    }

    private final Path folder;

    public PlanFileStorage(Path folder) {
        this.folder = folder;
    }

    // Папка из переменной окружения PLANS_DIR, иначе "plans" рядом с местом запуска
    public static PlanFileStorage fromEnvironment() {
        String dir = System.getenv("PLANS_DIR");
        if (dir == null || dir.isBlank()) {
            dir = "plans";
        }
        return new PlanFileStorage(Path.of(dir.trim()));
    }

    // Подходит ли имя файла: только .pdf и .docx
    public static boolean isPlanFile(String name) {
        String lower = name.toLowerCase();
        return lower.endsWith(".pdf") || lower.endsWith(".docx");
    }

    // Список файлов по алфавиту
    public List<PlanFile> list() throws IOException {
        List<PlanFile> files = new ArrayList<>();
        if (!Files.isDirectory(folder)) {
            return files; // ещё ничего не загружали
        }
        try (Stream<Path> paths = Files.list(folder)) {
            for (Path path : paths.sorted().toList()) {
                String name = path.getFileName().toString();
                if (Files.isRegularFile(path) && isPlanFile(name)) {
                    files.add(new PlanFile(name, Files.size(path)));
                }
            }
        }
        return files;
    }

    // Сохранить файл. Файл с таким же именем заменяется.
    public void save(String name, byte[] content) throws IOException {
        Files.createDirectories(folder);
        Files.write(pathOf(name), content);
    }

    // Удалить файл. false — такого файла нет.
    public boolean delete(String name) throws IOException {
        return Files.deleteIfExists(pathOf(name));
    }

    // Содержимое файла
    public byte[] read(String name) throws IOException {
        return Files.readAllBytes(pathOf(name));
    }

    // Путь к файлу в папке. Из имени берём только само имя без папок,
    // чтобы через "../" нельзя было записать файл куда-то ещё на сервере.
    private Path pathOf(String name) {
        try {
            String onlyName = Path.of(name.replace('\\', '/')).getFileName().toString();
            if (!isPlanFile(onlyName)) {
                throw new IllegalArgumentException("Можно только файлы .pdf и .docx");
            }
            return folder.resolve(onlyName);
        } catch (InvalidPathException e) {
            // Бывает, если сервис запущен без UTF-8 (LANG не задан): русские буквы в имени не проходят
            throw new IllegalArgumentException("Сервер не может сохранить файл с таким именем: " + name
                    + ". Запустите сервис с LANG=C.UTF-8 или переименуйте файл латиницей");
        }
    }
}
