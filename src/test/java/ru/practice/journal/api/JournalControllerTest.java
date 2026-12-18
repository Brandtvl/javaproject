package ru.practice.journal.api;

import io.javalin.Javalin;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import ru.practice.journal.Main;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

// Отправляем на POST /api/journal настоящие файлы из src/test/resources, как это делает браузер.
class JournalControllerTest {

    private static final String GROUP = "2Р1-НН-9.24";
    private static final String BOUNDARY = "----testBoundary12345";

    private Javalin app;

    @BeforeEach
    void startServer() {
        app = Main.createApp();
        app.start(0); // 0 = любой свободный порт
    }

    @AfterEach
    void stopServer() {
        app.stop();
    }

    // Собираем тело multipart/form-data руками.
    // Каждое поле: разделитель, заголовок с именем поля, пустая строка, содержимое.
    private static class Form {
        private final ByteArrayOutputStream body = new ByteArrayOutputStream();

        Form text(String name, String value) {
            write("--" + BOUNDARY + "\r\n"
                    + "Content-Disposition: form-data; name=\"" + name + "\"\r\n\r\n"
                    + value + "\r\n");
            return this;
        }

        Form file(String name, String resource) throws Exception {
            write("--" + BOUNDARY + "\r\n"
                    + "Content-Disposition: form-data; name=\"" + name + "\"; filename=\"" + resource + "\"\r\n"
                    + "Content-Type: application/octet-stream\r\n\r\n");
            body.write(bytes(resource));
            write("\r\n");
            return this;
        }

        Form fileContent(String name, byte[] content) {
            write("--" + BOUNDARY + "\r\n"
                    + "Content-Disposition: form-data; name=\"" + name + "\"; filename=\"bad.docx\"\r\n"
                    + "Content-Type: application/octet-stream\r\n\r\n");
            body.writeBytes(content);
            write("\r\n");
            return this;
        }

        byte[] build() {
            write("--" + BOUNDARY + "--\r\n");
            return body.toByteArray();
        }

        private void write(String text) {
            body.writeBytes(text.getBytes(StandardCharsets.UTF_8));
        }
    }

    private static byte[] bytes(String resource) throws Exception {
        try (InputStream in = JournalControllerTest.class.getResourceAsStream("/" + resource)) {
            assertNotNull(in, "нет файла " + resource + " в src/test/resources");
            return in.readAllBytes();
        }
    }

    private static byte[] unknownSubjectDocx() throws Exception {
        try (XWPFDocument doc = new XWPFDocument();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {

            doc.createParagraph().createRun().setText(
                    "Тематический план и содержание учебной дисциплины Несуществующий предмет"
            );

            doc.write(out);
            return out.toByteArray();
        }
    }

    private HttpResponse<byte[]> post(Form form) throws Exception {
        return post("/api/journal", form);
    }

    private HttpResponse<byte[]> post(String path, Form form) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + app.port() + path))
                .header("Content-Type", "multipart/form-data; boundary=" + BOUNDARY)
                .POST(HttpRequest.BodyPublishers.ofByteArray(form.build()))
                .build();
        return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofByteArray());
    }

    private static String text(HttpResponse<byte[]> response) {
        return new String(response.body(), StandardCharsets.UTF_8);
    }

    // Зачётные ведомости: тематические планы не нужны
    @Test
    void generateStatements() throws Exception {
        HttpResponse<byte[]> response = post("/api/statements", new Form()
                .file("contingent", "contingent.docx")
                .file("fgos", "fgos_schedule.xlsx")
                .file("academicPerformance", "academic_performance.xlsx")
                .text("group", GROUP));

        assertEquals(200, response.statusCode());
        assertTrue(response.headers().firstValue("Content-Disposition").orElse("").contains("statements.xlsx"));
        try (Workbook book = new XSSFWorkbook(new ByteArrayInputStream(response.body()))) {
            assertEquals("Сводная ведомость", book.getSheetAt(0).getSheetName());
        }
    }

    @Test
    void statementsWithoutFilesIsError() throws Exception {
        HttpResponse<byte[]> response = post("/api/statements", new Form().text("group", GROUP));
        assertEquals(400, response.statusCode());
        assertTrue(text(response).contains("контингент"));
    }

    @Test
    void generateJournalFromRealFiles() throws Exception {
        HttpResponse<byte[]> response = post(new Form()
                .file("contingent", "contingent.docx")
                .file("thematicPlan", "thematic_plan.docx")
                .file("fgos", "fgos_schedule.xlsx")
                .file("academicPerformance", "academic_performance.xlsx")
                .text("group", GROUP));

        assertEquals(200, response.statusCode());
        assertTrue(response.headers()
                .firstValue("X-Subject-Warnings")
                .isEmpty());
        assertEquals("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                response.headers().firstValue("Content-Type").orElse(""));

        // Имя файла: запасное латиницей и настоящее "Журнал 2Р1-НН-9.24.xlsx" в UTF-8
        String disposition = response.headers().firstValue("Content-Disposition").orElse("");
        assertTrue(disposition.startsWith("attachment; filename=\"journal.xlsx\""));
        assertTrue(disposition.contains("filename*=UTF-8''%D0%96%D1%83%D1%80%D0%BD%D0%B0%D0%BB%20"));

        // Ответ открывается как книга Excel: 13 предметов по 2 листа
        try (Workbook workbook = new XSSFWorkbook(new ByteArrayInputStream(response.body()))) {
            assertEquals(26, workbook.getNumberOfSheets());
            assertNotNull(workbook.getSheet("Ж ОГСЭ.03 Психология общения"));
        }
    }

    // Тематические планы — несколько PDF в одном поле (как при выборе нескольких файлов в браузере)
    @Test
    void severalPdfPlans() throws Exception {
        HttpResponse<byte[]> response = post(new Form()
                .file("contingent", "contingent.docx")
                .file("thematicPlan", "plans/ogse-en.pdf")
                .file("thematicPlan", "plans/op.pdf")
                .file("thematicPlan", "plans/pm.pdf")
                .file("thematicPlan", "plans/up-pp.pdf")
                .file("fgos", "fgos_schedule.xlsx")
                .file("academicPerformance", "academic_performance.xlsx")
                .text("group", GROUP));

        assertEquals(200, response.statusCode());
        try (Workbook workbook = new XSSFWorkbook(new ByteArrayInputStream(response.body()))) {
            assertEquals(26, workbook.getNumberOfSheets());
        }
    }

    @Test
    void withoutThematicPlanIsError() throws Exception {
        HttpResponse<byte[]> response = post(new Form()
                .file("contingent", "contingent.docx")
                .file("fgos", "fgos_schedule.xlsx")
                .file("academicPerformance", "academic_performance.xlsx")
                .text("group", GROUP));

        assertEquals(400, response.statusCode());
        assertTrue(text(response).contains("Загрузите файл тематических планов"));
    }

    @Test
    void withoutContingentIsError() throws Exception {
        HttpResponse<byte[]> response = post(new Form()
                .file("thematicPlan", "thematic_plan.docx")
                .file("fgos", "fgos_schedule.xlsx")
                .file("academicPerformance", "academic_performance.xlsx")
                .text("group", GROUP));

        assertEquals(400, response.statusCode());
        assertTrue(text(response).contains("Загрузите файл контингента"));
    }

    @Test
    void withoutGroupIsError() throws Exception {
        HttpResponse<byte[]> response = post(new Form()
                .file("contingent", "contingent.docx")
                .file("thematicPlan", "thematic_plan.docx")
                .file("fgos", "fgos_schedule.xlsx")
                .file("academicPerformance", "academic_performance.xlsx")
                .text("group", "  "));

        assertEquals(400, response.statusCode());
        assertTrue(text(response).contains("Укажите группу"));
    }

    @Test
    void unknownGroupIsError() throws Exception {
        HttpResponse<byte[]> response = post(new Form()
                .file("contingent", "contingent.docx")
                .file("thematicPlan", "thematic_plan.docx")
                .file("fgos", "fgos_schedule.xlsx")
                .file("academicPerformance", "academic_performance.xlsx")
                .text("group", "9Х9-НЕТ"));

        assertEquals(400, response.statusCode());
        assertTrue(text(response).contains("В файле контингента нет студентов группы 9Х9-НЕТ"));
    }

    @Test
    void brokenFileIsError() throws Exception {
        // Вместо docx — просто текст: должна быть ошибка 400, а не 500
        HttpResponse<byte[]> response = post(new Form()
                .fileContent("contingent", "это не docx".getBytes(StandardCharsets.UTF_8))
                .file("thematicPlan", "thematic_plan.docx")
                .file("fgos", "fgos_schedule.xlsx")
                .file("academicPerformance", "academic_performance.xlsx")
                .text("group", GROUP));

        assertEquals(400, response.statusCode());
        assertTrue(text(response).contains("Файл контингента не открывается"));
    }

    @Test
    void emptyFileIsError() throws Exception {
        // Файл расписания 0 байт
        HttpResponse<byte[]> response = post(new Form()
                .file("contingent", "contingent.docx")
                .file("thematicPlan", "thematic_plan.docx")
                .fileContent("fgos", new byte[0])
                .file("academicPerformance", "academic_performance.xlsx")
                .text("group", GROUP));

        assertEquals(400, response.statusCode());
        assertTrue(text(response).contains("Файл расписания ФГОС пустой"));
    }

    @Test
    void docxInsteadOfXlsxIsError() throws Exception {
        // Перепутали поля: в успеваемость загрузили docx
        HttpResponse<byte[]> response = post(new Form()
                .file("contingent", "contingent.docx")
                .file("thematicPlan", "thematic_plan.docx")
                .file("fgos", "fgos_schedule.xlsx")
                .file("academicPerformance", "contingent.docx")
                .text("group", GROUP));

        assertEquals(400, response.statusCode());
        assertTrue(text(response).contains("Файл успеваемости не открывается. Нужен файл Excel (.xlsx)"));
    }
    @Test
    void warnsAboutUnknownSubject() throws Exception {
        HttpResponse<byte[]> response = post(new Form()
                .file("contingent", "contingent.docx")
                .fileContent("thematicPlan", unknownSubjectDocx())
                .file("fgos", "fgos_schedule.xlsx")
                .file("academicPerformance", "academic_performance.xlsx")
                .text("group", GROUP));

        assertEquals(200, response.statusCode());

        String encodedWarnings = response.headers()
                .firstValue("X-Subject-Warnings")
                .orElseThrow();

        String warnings = new String(
                Base64.getDecoder().decode(encodedWarnings),
                StandardCharsets.UTF_8
        );

        assertTrue(warnings.contains("Несуществующий предмет"));
    }

    @Test
    void allGroupsInOneZip() throws Exception {
        // В файлах две группы: 2Р1 и 2Д1. Поле "Группа" не нужно
        HttpResponse<byte[]> response = post("/api/journals", new Form()
                .file("contingent", "two_groups/contingent.docx")
                .file("thematicPlan", "two_groups/thematic_plan.docx")
                .file("fgos", "two_groups/fgos_schedule.xlsx")
                .file("academicPerformance", "two_groups/academic_performance.xlsx"));

        assertEquals(200, response.statusCode());
        assertEquals("application/zip", response.headers().firstValue("Content-Type").orElse(""));

        // Что лежит в архиве
        List<String> names = new ArrayList<>();
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(response.body()))) {
            for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                names.add(entry.getName());
            }
        }
        // На каждую группу — журнал и зачётные ведомости
        assertEquals(List.of("Журнал 2Д1-НН-9.24.xlsx", "Ведомости 2Д1-НН-9.24.xlsx",
                "Журнал 2Р1-НН-9.24.xlsx", "Ведомости 2Р1-НН-9.24.xlsx"), names);

        // 2П1 есть в успеваемости (студенты двух групп), но нет в контингенте — пропущена
        String warnings = new String(Base64.getDecoder().decode(
                response.headers().firstValue("X-Subject-Warnings").orElseThrow()), StandardCharsets.UTF_8);
        assertTrue(warnings.contains("2П1-НН-9.24"));
    }
}
