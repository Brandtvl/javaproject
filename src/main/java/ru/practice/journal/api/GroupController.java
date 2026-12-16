
package ru.practice.journal.api;

import io.javalin.http.Context;
import io.javalin.http.UploadedFile;
import ru.practice.journal.parser.AcademicPerformanceParser;
import ru.practice.journal.parser.BadFileException;

import java.io.InputStream;
import java.util.Map;

public class GroupController {

    private final AcademicPerformanceParser parser;

    public GroupController(AcademicPerformanceParser parser) {
        this.parser = parser;
    }

    // POST /api/groups - получить список групп из Excel
    public void getAll(Context ctx) {
        UploadedFile file = ctx.uploadedFile("academicPerformance");

        if (file == null) {
            ctx.status(400).json(Map.of("error", "Загрузите файл успеваемости"));
            return;
        }

        try (InputStream in = file.content()) {
            ctx.json(parser.readGroups(in));
        } catch (BadFileException e) {
            // Понятная ошибка: "файл пустой", "нет листа «Отчет»" и т.п.
            ctx.status(400).json(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            ctx.status(400).json(Map.of("error", "Не удалось прочитать файл успеваемости"));
        }
    }
}
