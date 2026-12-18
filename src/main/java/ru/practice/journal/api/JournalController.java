package ru.practice.journal.api;

import io.javalin.http.Context;
import io.javalin.http.UploadedFile;
import ru.practice.journal.excel.JournalException;
import ru.practice.journal.excel.JournalGenerator;
import ru.practice.journal.excel.JournalGenerationResult;
import ru.practice.journal.excel.StatementGenerator;
import ru.practice.journal.parser.AcademicPerformanceParser;
import ru.practice.journal.parser.BadFileException;
import ru.practice.journal.repository.PlanRepository;
import ru.practice.journal.storage.PlanFileStorage;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class JournalController {

    private static final String XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

    private final JournalGenerator generator;
    private final PlanFileStorage storage; // тематические планы на сервере (может быть null)
    private final StatementGenerator statements; // зачётные ведомости для ZIP (может быть null)

    public JournalController(JournalGenerator generator) {
        this(generator, null);
    }

    public JournalController(JournalGenerator generator, PlanFileStorage storage) {
        this(generator, storage, null);
    }

    public JournalController(JournalGenerator generator, PlanFileStorage storage, StatementGenerator statements) {
        this.generator = generator;
        this.storage = storage;
        this.statements = statements;
    }

    // POST /api/journal — собрать журнал и отдать файл .xlsx.
    // Сайт присылает форму (multipart/form-data): 4 файла, номер группы
    // и (необязательно) группу в расписании.
    public void generate(Context ctx) {
        // 1. Достаём файлы по именам полей формы. Если файла нет, будет null
        UploadedFile contingent = ctx.uploadedFile("contingent");
        UploadedFile fgos = ctx.uploadedFile("fgos");
        UploadedFile academicPerformance = ctx.uploadedFile("academicPerformance");
        String group = ctx.formParam("group");
        // Необязательное поле: как группа подписана в недельной сетке расписания ("2Д/24-1")
        String scheduleGroup = ctx.formParam("scheduleGroup");

        // 2. Проверяем, что всё на месте
        if (contingent == null) {
            error(ctx, "Загрузите файл контингента");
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

        // 3. Собираем журнал. try (...) сам закроет все файлы после работы
        JournalGenerationResult result;
        try (InputStream c = contingent.content();
             InputStream f = fgos.content();
             InputStream a = academicPerformance.content()) {
            ThematicPlans plans = readThematicPlans(ctx);
            if (plans.docx == null && plans.pdf.getSubjects().isEmpty()) {
                error(ctx, "Загрузите файл тематических планов (или добавьте планы на сервер в блоке «Тематические планы на сервере»)");
                return;
            }
            result = generator.generateWithWarnings(c, docxStream(plans), f, a, group, scheduleGroup, plans.pdf);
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

    // POST /api/journals — журналы на ВСЕ группы из файла успеваемости, одним ZIP-архивом.
    // Те же 4 файла, что и для одного журнала. Внутри архива "Журнал <группа>.xlsx" на каждую группу.
    // Группу, на которую журнал не собрался (например, её нет в контингенте), пропускаем
    // и пишем причину в заголовок X-Subject-Warnings.
    public void generateAll(Context ctx) {
        UploadedFile contingent = ctx.uploadedFile("contingent");
        UploadedFile fgos = ctx.uploadedFile("fgos");
        UploadedFile academicPerformance = ctx.uploadedFile("academicPerformance");
        if (contingent == null || fgos == null || academicPerformance == null) {
            error(ctx, "Загрузите все 4 файла");
            return;
        }

        List<String> warnings = new ArrayList<>();
        ByteArrayOutputStream zipBytes = new ByteArrayOutputStream();
        int journals = 0;

        try {
            // Файлы читаем в память один раз: для каждой группы нужен новый поток из тех же байтов
            byte[] c = contingent.content().readAllBytes();
            ThematicPlans plans = readThematicPlans(ctx); // PDF читаем один раз на все группы
            if (plans.docx == null && plans.pdf.getSubjects().isEmpty()) {
                error(ctx, "Загрузите файл тематических планов (или добавьте планы на сервер в блоке «Тематические планы на сервере»)");
                return;
            }
            byte[] f = fgos.content().readAllBytes();
            byte[] a = academicPerformance.content().readAllBytes();

            List<String> groups = new AcademicPerformanceParser().readGroups(new ByteArrayInputStream(a));

            try (ZipOutputStream zip = new ZipOutputStream(zipBytes)) {
                for (String group : groups) {
                    byte[] xlsx;
                    try {
                        xlsx = generator.generateWithWarnings(
                                new ByteArrayInputStream(c), docxStream(plans),
                                new ByteArrayInputStream(f), new ByteArrayInputStream(a), group, null, plans.pdf
                        ).getXlsx();
                    } catch (JournalException | BadFileException e) {
                        warnings.add(group + ": " + e.getMessage());
                        continue; // эту группу пропускаем, остальные собираем дальше
                    }
                    zip.putNextEntry(new ZipEntry("Журнал " + group.replace("/", "-") + ".xlsx"));
                    zip.write(xlsx);
                    zip.closeEntry();
                    journals++;

                    // Рядом с журналом кладём зачётные ведомости этой группы
                    if (statements != null) {
                        try {
                            byte[] statementXlsx = statements.generate(new ByteArrayInputStream(c),
                                    new ByteArrayInputStream(f), new ByteArrayInputStream(a), group, null,
                                    ctx.formParam("academicYear"));
                            zip.putNextEntry(new ZipEntry("Ведомости " + group.replace("/", "-") + ".xlsx"));
                            zip.write(statementXlsx);
                            zip.closeEntry();
                        } catch (JournalException | BadFileException e) {
                            warnings.add(group + " (ведомости): " + e.getMessage());
                        }
                    }
                }
            }
        } catch (BadFileException e) {
            error(ctx, e.getMessage());
            return;
        } catch (Exception e) {
            e.printStackTrace();
            error(ctx, "Не удалось прочитать файлы. Проверьте, что они правильные");
            return;
        }

        if (journals == 0) {
            error(ctx, "Не получилось собрать ни одного журнала. " + String.join("; ", warnings));
            return;
        }

        ctx.header("Content-Disposition", "attachment; filename=\"journals.zip\"");
        ctx.contentType("application/zip");
        if (!warnings.isEmpty()) {
            ctx.header("X-Subject-Warnings", Base64.getEncoder().encodeToString(
                    String.join("; ", warnings).getBytes(StandardCharsets.UTF_8)));
        }
        ctx.result(zipBytes.toByteArray());
    }

    // Тематические планы из поля thematicPlan. Файлов можно выбрать сколько угодно:
    // все .pdf ("Комплект РП ...") читаем вместе, .docx (старый формат) — один.
    // Если в форме файлов нет, берём файлы, которые хранятся на сервере.
    private static class ThematicPlans {
        PlanRepository pdf;
        byte[] docx; // null, если docx не загрузили
    }

    private ThematicPlans readThematicPlans(Context ctx) throws IOException {
        List<InputStream> pdfFiles = new ArrayList<>();
        ThematicPlans plans = new ThematicPlans();
        // имя файла -> содержимое
        Map<String, byte[]> files = new LinkedHashMap<>();
        for (UploadedFile file : ctx.uploadedFiles("thematicPlan")) {
            files.put(file.filename(), file.content().readAllBytes());
        }
        if (files.isEmpty() && storage != null) {
            for (PlanFileStorage.PlanFile file : storage.list()) {
                files.put(file.name(), storage.read(file.name()));
            }
        }

        for (Map.Entry<String, byte[]> file : files.entrySet()) {
            if (file.getKey().toLowerCase().endsWith(".pdf")) {
                pdfFiles.add(new ByteArrayInputStream(file.getValue()));
            } else {
                plans.docx = file.getValue();
            }
        }
        plans.pdf = PlanRepository.fromPdfs(pdfFiles);
        return plans;
    }

    // Для каждой группы нужен новый поток из тех же байтов docx
    private static InputStream docxStream(ThematicPlans plans) {
        return plans.docx == null ? null : new ByteArrayInputStream(plans.docx);
    }

    private void error(Context ctx, String text) {
        ctx.status(400).json(Map.of("error", text));
    }
}
