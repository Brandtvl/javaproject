package ru.practice.journal.api;

import io.javalin.http.Context;
import io.javalin.http.UploadedFile;
import ru.practice.journal.excel.JournalException;
import ru.practice.journal.excel.JournalGenerator;
import ru.practice.journal.excel.JournalGenerationResult;
import ru.practice.journal.parser.BadFileException;

import java.io.InputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Base64;

public class JournalController {

    private static final String XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

    private final JournalGenerator generator;

    public JournalController(JournalGenerator generator) {
        this.generator = generator;
    }

    // POST /api/journal — собрать журнал и отдать файл .xlsx.
    // Сайт присылает форму (multipart/form-data): 4 файла и номер группы.
    public void generate(Context ctx) {
        // 1. Достаём файлы по именам полей формы. Если файла нет, будет null
        UploadedFile contingent = ctx.uploadedFile("contingent");
        UploadedFile thematicPlan = ctx.uploadedFile("thematicPlan");
        UploadedFile fgos = ctx.uploadedFile("fgos");
        UploadedFile academicPerformance = ctx.uploadedFile("academicPerformance");
        String group = ctx.formParam("group");

        // 2. Проверяем, что всё на месте
        if (contingent == null) {
            error(ctx, "Загрузите файл контингента");
            return;
        }
        if (thematicPlan == null) {
            error(ctx, "Загрузите файл тематических планов");
            return;
        }
        if (fgos == null) {
            error(ctx, "Загрузите файл расписания ФГОС");
            return;
        }
        if (academicPerformance == null) {
            error(ctx, "Загрузите файл успеваемости");
            return;
        }
        if (group == null || group.isBlank()) {
            error(ctx, "Укажите группу");
            return;
        }
        group = group.trim();

        // 3. Собираем журнал. try (...) сам закроет все 4 файла после работы
        JournalGenerationResult result;
        try (InputStream c = contingent.content();
             InputStream t = thematicPlan.content();
             InputStream f = fgos.content();
             InputStream a = academicPerformance.content()) {
            result = generator.generateWithWarnings(c, t, f, a, group);
        } catch (JournalException | BadFileException e) {
            // Понятная ошибка, например "нет студентов группы ..." или "файл пустой"
            error(ctx, e.getMessage());
            return;
        } catch (Exception e) {
            // Файл не того формата, битый или не та структура внутри.
            // Подробности пишем в консоль сервера, человеку — общий текст.
            e.printStackTrace();
            error(ctx, "Не удалось прочитать файлы. Проверьте, что они правильные");
            return;
        }

        // 4. Отдаём файл. "attachment" = браузер скачает его, а не откроет.
        // В обычном filename русские буквы нельзя, поэтому пишем два имени:
        // filename — запасное латиницей, filename* — настоящее, закодированное в UTF-8.
        String fileName = "Журнал " + group + ".xlsx";
        String encoded = URLEncoder.encode(fileName, StandardCharsets.UTF_8).replace("+", "%20");
        ctx.header("Content-Disposition",
                "attachment; filename=\"journal.xlsx\"; filename*=UTF-8''" + encoded);
        ctx.contentType(XLSX);

        if (!result.getWarnings().isEmpty()) {
            String warnings = String.join("; ", result.getWarnings());

            String encodedWarnings = Base64.getEncoder().encodeToString(
                    warnings.getBytes(StandardCharsets.UTF_8)
            );

            ctx.header("X-Subject-Warnings", encodedWarnings);
        }

        ctx.result(result.getXlsx());
    }

    private void error(Context ctx, String text) {
        ctx.status(400).json(Map.of("error", text));
    }
}
