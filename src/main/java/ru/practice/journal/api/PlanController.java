package ru.practice.journal.api;

import io.javalin.http.Context;
import io.javalin.http.UploadedFile;
import ru.practice.journal.storage.PlanFileStorage;

import java.io.IOException;
import java.util.List;
import java.util.Map;

// Тематические планы, которые хранятся на сервере (страница «Журнал», блок «Тематические планы»).
public class PlanController {

    private final PlanFileStorage storage;

    public PlanController(PlanFileStorage storage) {
        this.storage = storage;
    }

    // GET /api/plans — список файлов: [{"name": "...pdf", "size": 926897}, ...]
    public void getAll(Context ctx) throws IOException {
        ctx.json(storage.list());
    }

    // POST /api/plans — загрузить один или несколько файлов (поле формы "files").
    // Файл с таким же именем заменяется новым.
    public void upload(Context ctx) throws IOException {
        List<UploadedFile> files = ctx.uploadedFiles("files");
        if (files.isEmpty()) {
            error(ctx, "Выберите файлы тематических планов");
            return;
        }
        // Сначала проверяем все имена, чтобы не сохранить половину файлов
        for (UploadedFile file : files) {
            if (!PlanFileStorage.isPlanFile(file.filename())) {
                error(ctx, "Можно загружать только .pdf и .docx: " + file.filename());
                return;
            }
        }
        try {
            for (UploadedFile file : files) {
                storage.save(file.filename(), file.content().readAllBytes());
            }
        } catch (IllegalArgumentException e) {
            error(ctx, e.getMessage()); // например, имя файла не подходит серверу
            return;
        }
        ctx.status(201).json(storage.list());
    }

    // DELETE /api/plans?name=... — удалить файл
    public void delete(Context ctx) throws IOException {
        String name = ctx.queryParam("name");
        boolean deleted;
        try {
            deleted = name != null && PlanFileStorage.isPlanFile(name) && storage.delete(name);
        } catch (IllegalArgumentException e) {
            deleted = false; // имя, которое сервер не может прочитать, — такого файла точно нет
        }
        if (!deleted) {
            ctx.status(404).json(Map.of("error", "Файл не найден"));
            return;
        }
        ctx.json(storage.list());
    }

    private void error(Context ctx, String text) {
        ctx.status(400).json(Map.of("error", text));
    }
}
