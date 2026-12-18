package ru.practice.journal.api;

import io.javalin.http.Context;
import io.javalin.http.UploadedFile;
import ru.practice.journal.excel.JournalException;
import ru.practice.journal.excel.StatementGenerator;
import ru.practice.journal.parser.BadFileException;

import java.io.InputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;

// POST /api/statements — зачётные ведомости группы, файл .xlsx.
// Поля формы те же, что у журнала, но тематические планы не нужны:
// contingent, fgos, academicPerformance, group и (необязательно) scheduleGroup и academicYear.
public class StatementController {

    private static final String XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

    private final StatementGenerator generator;

    public StatementController(StatementGenerator generator) {
        this.generator = generator;
    }

    public void generate(Context ctx) {
        UploadedFile contingent = ctx.uploadedFile("contingent");
        UploadedFile fgos = ctx.uploadedFile("fgos");
        UploadedFile academicPerformance = ctx.uploadedFile("academicPerformance");
        String group = ctx.formParam("group");
        String scheduleGroup = ctx.formParam("scheduleGroup");
        String academicYear = ctx.formParam("academicYear"); // учебный год с сайта, может быть пустым

        if (contingent == null || fgos == null || academicPerformance == null) {
            error(ctx, "Для ведомостей загрузите контингент, расписание ФГОС и успеваемость LXP");
            return;
        }
        if (group == null || group.isBlank()) {
            error(ctx, "Укажите группу");
            return;
        }
        group = group.trim();

        byte[] xlsx;
        try (InputStream c = contingent.content();
             InputStream f = fgos.content();
             InputStream a = academicPerformance.content()) {
            xlsx = generator.generate(c, f, a, group, scheduleGroup, academicYear);
        } catch (JournalException | BadFileException e) {
            error(ctx, e.getMessage());
            return;
        } catch (Exception e) {
            e.printStackTrace();
            error(ctx, "Не удалось прочитать файлы. Проверьте, что они правильные");
            return;
        }

        // Русское имя файла — через filename*, как у журнала
        String fileName = "Ведомости " + group + ".xlsx";
        String encoded = URLEncoder.encode(fileName, StandardCharsets.UTF_8).replace("+", "%20");
        ctx.header("Content-Disposition",
                "attachment; filename=\"statements.xlsx\"; filename*=UTF-8''" + encoded);
        ctx.contentType(XLSX);
        ctx.result(xlsx);
    }

    private void error(Context ctx, String text) {
        ctx.status(400).json(Map.of("error", text));
    }
}
