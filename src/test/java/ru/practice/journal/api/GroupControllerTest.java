
package ru.practice.journal.api;

import io.javalin.Javalin;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import ru.practice.journal.Main;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GroupControllerTest {

    private static final String BOUNDARY = "----testBoundary12345";

    private Javalin app;

    @BeforeEach
    void startServer() {
        app = Main.createApp();
        app.start(0);
    }

    @AfterEach
    void stopServer() {
        app.stop();
    }

    // Читаем Excel-файл из src/test/resources
    private static byte[] readFile() throws Exception {
        try (InputStream in = GroupControllerTest.class
                .getResourceAsStream("/academic_performance.xlsx")) {

            assertNotNull(in, "Нет файла academic_performance.xlsx");
            return in.readAllBytes();
        }
    }

    // Создаём тело запроса с Excel-файлом
    private static byte[] fileBody() throws Exception {
        ByteArrayOutputStream body = new ByteArrayOutputStream();

        body.writeBytes(("--" + BOUNDARY + "\r\n"
                + "Content-Disposition: form-data; name=\"academicPerformance\"; filename=\"academic_performance.xlsx\"\r\n"
                + "Content-Type: application/octet-stream\r\n\r\n")
                .getBytes(StandardCharsets.UTF_8));

        body.writeBytes(readFile());

        body.writeBytes(("\r\n--" + BOUNDARY + "--\r\n")
                .getBytes(StandardCharsets.UTF_8));

        return body.toByteArray();
    }

    // Создаём пустую форму без файла
    private static byte[] emptyBody() {
        return ("--" + BOUNDARY + "--\r\n")
                .getBytes(StandardCharsets.UTF_8);
    }

    // Отправляем POST-запрос на /api/groups
    private HttpResponse<String> post(byte[] body) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(
                        URI.create("http://localhost:" + app.port() + "/api/groups"))
                .header("Content-Type", "multipart/form-data; boundary=" + BOUNDARY)
                .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                .build();

        return HttpClient.newHttpClient().send(
                request,
                HttpResponse.BodyHandlers.ofString()
        );
    }

    @Test
    void returnsGroupsFromFile() throws Exception {
        HttpResponse<String> response = post(fileBody());

        assertEquals(200, response.statusCode());
        assertTrue(response.body().contains("2Р1-НН-9.24"));
    }

    @Test
    void withoutFileIsError() throws Exception {
        HttpResponse<String> response = post(emptyBody());

        assertEquals(400, response.statusCode());
        assertTrue(response.body().contains("Загрузите файл успеваемости"));
    }
}
