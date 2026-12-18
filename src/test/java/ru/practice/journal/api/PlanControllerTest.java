package ru.practice.journal.api;

import io.javalin.Javalin;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ru.practice.journal.Main;
import ru.practice.journal.storage.PlanFileStorage;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

// Тематические планы, которые хранятся на сервере: /api/plans и сборка журнала без файлов планов в форме
class PlanControllerTest {

    private static final String BOUNDARY = "----testBoundary12345";

    @TempDir
    Path folder; // временная папка вместо настоящей "plans", JUnit удалит её после теста

    private Javalin app;

    @BeforeEach
    void startServer() {
        app = Main.createApp(new PlanFileStorage(folder));
        app.start(0);
    }

    @AfterEach
    void stopServer() {
        app.stop();
    }

    // Тело multipart/form-data: несколько файлов (поле, имя файла, путь в src/test/resources)
    private static byte[] multipart(String[][] files, String... texts) throws Exception {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        for (String[] f : files) {
            body.writeBytes(("--" + BOUNDARY + "\r\nContent-Disposition: form-data; name=\"" + f[0]
                    + "\"; filename=\"" + f[1] + "\"\r\nContent-Type: application/octet-stream\r\n\r\n")
                    .getBytes(StandardCharsets.UTF_8));
            body.writeBytes(resource(f[2]));
            body.writeBytes("\r\n".getBytes(StandardCharsets.UTF_8));
        }
        for (int i = 0; i < texts.length; i += 2) {
            body.writeBytes(("--" + BOUNDARY + "\r\nContent-Disposition: form-data; name=\"" + texts[i]
                    + "\"\r\n\r\n" + texts[i + 1] + "\r\n").getBytes(StandardCharsets.UTF_8));
        }
        body.writeBytes(("--" + BOUNDARY + "--\r\n").getBytes(StandardCharsets.UTF_8));
        return body.toByteArray();
    }

    private static byte[] resource(String path) throws Exception {
        try (InputStream in = PlanControllerTest.class.getResourceAsStream("/" + path)) {
            return in.readAllBytes();
        }
    }

    private HttpResponse<String> send(String method, String path, byte[] body) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + app.port() + path));
        if (body == null) {
            request.method(method, HttpRequest.BodyPublishers.noBody());
        } else {
            request.header("Content-Type", "multipart/form-data; boundary=" + BOUNDARY)
                    .method(method, HttpRequest.BodyPublishers.ofByteArray(body));
        }
        return HttpClient.newHttpClient().send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void uploadListReplaceDelete() throws Exception {
        // Пусто
        assertEquals("[]", send("GET", "/api/plans", null).body());

        // Загружаем два PDF сразу
        HttpResponse<String> upload = send("POST", "/api/plans", multipart(new String[][]{
                {"files", "Комплект РП ОП.pdf", "plans/op.pdf"},
                {"files", "Комплект РП ПМ.pdf", "plans/pm.pdf"}}));
        assertEquals(201, upload.statusCode());
        assertTrue(Files.exists(folder.resolve("Комплект РП ОП.pdf")));

        String list = send("GET", "/api/plans", null).body();
        assertTrue(list.contains("Комплект РП ОП.pdf"), list);
        assertTrue(list.contains("Комплект РП ПМ.pdf"), list);

        // Файл с тем же именем заменяет старый
        send("POST", "/api/plans", multipart(new String[][]{{"files", "Комплект РП ОП.pdf", "plans/up-pp.pdf"}}));
        assertArrayEquals(resource("plans/up-pp.pdf"), Files.readAllBytes(folder.resolve("Комплект РП ОП.pdf")));

        // Удаляем
        String name = URLEncoder.encode("Комплект РП ПМ.pdf", StandardCharsets.UTF_8);
        assertEquals(200, send("DELETE", "/api/plans?name=" + name, null).statusCode());
        assertFalse(Files.exists(folder.resolve("Комплект РП ПМ.pdf")));
        assertEquals(404, send("DELETE", "/api/plans?name=" + name, null).statusCode());
    }

    @Test
    void onlyPdfAndDocx() throws Exception {
        HttpResponse<String> response = send("POST", "/api/plans",
                multipart(new String[][]{{"files", "расписание.xlsx", "fgos_schedule.xlsx"}}));
        assertEquals(400, response.statusCode());
        assertTrue(response.body().contains("только .pdf и .docx"));
    }

    @Test
    void fileCannotBeSavedOutsideFolder() throws Exception {
        // "../" в имени отбрасывается: файл ложится в папку планов
        send("POST", "/api/plans", multipart(new String[][]{{"files", "../hack.pdf", "plans/op.pdf"}}));
        assertFalse(Files.exists(folder.getParent().resolve("hack.pdf")));
        assertTrue(Files.exists(folder.resolve("hack.pdf")));
    }

    @Test
    void journalUsesPlansFromServer() throws Exception {
        // Без планов на сервере и в форме — понятная ошибка
        String[][] files = {
                {"contingent", "contingent.docx", "contingent.docx"},
                {"fgos", "fgos_schedule.xlsx", "fgos_schedule.xlsx"},
                {"academicPerformance", "academic_performance.xlsx", "academic_performance.xlsx"}};
        HttpResponse<String> noPlans = send("POST", "/api/journal", multipart(files, "group", "2Р1-НН-9.24"));
        assertEquals(400, noPlans.statusCode());
        assertTrue(noPlans.body().contains("Загрузите файл тематических планов"));

        // Кладём план на сервер — журнал собирается без файлов планов в форме
        Files.write(folder.resolve("plan.docx"), resource("thematic_plan.docx"));
        HttpResponse<String> journal = send("POST", "/api/journal", multipart(files, "group", "2Р1-НН-9.24"));
        assertEquals(200, journal.statusCode());
    }
}
