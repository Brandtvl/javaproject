package ru.practice.journal.api;

import io.javalin.Javalin;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import ru.practice.journal.Main;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TeacherControllerTest {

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

    private HttpResponse<String> get(String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + app.port() + path)).build();
        return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> post(String path, String json) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + app.port() + path))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json))
                .build();
        return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> delete(String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + app.port() + path))
                .DELETE()
                .build();
        return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
    }

    // Русские буквы и пробелы в адресе нужно закодировать
    private String encode(String text) {
        return URLEncoder.encode(text, StandardCharsets.UTF_8);
    }

    @Test
    void getTeachers() throws Exception {
        HttpResponse<String> response = get("/api/teachers");
        assertEquals(200, response.statusCode());
        assertTrue(response.body().contains("Калинина В.Н."));
        assertTrue(response.body().contains("Царева Ю.Е."));
    }

    @Test
    void getSubjects() throws Exception {
        HttpResponse<String> response = get("/api/subjects");
        assertEquals(200, response.statusCode());
        assertTrue(response.body().contains("\"fgosName\":\"ОГСЭ.05 Физическая культура\""));
        assertTrue(response.body().contains("\"otherName\":\"Физ-ра\""));
    }

    @Test
    void deleteTeacher() throws Exception {
        // Гуськов ведёт один предмет (Юлин теперь ведёт два: у 2Р1 и у 2Д1)
        HttpResponse<String> response = delete("/api/teachers?fio=" + encode("Гуськов Д.А.")
                + "&subject=" + encode("МДК.05.02 Разработка кода информационных систем"));
        assertEquals(200, response.statusCode());
        assertFalse(get("/api/teachers").body().contains("Гуськов Д.А."));
    }

    @Test
    void deleteUnknownTeacherIsError() throws Exception {
        HttpResponse<String> response = delete("/api/teachers?fio=" + encode("Нет Такого")
                + "&subject=" + encode("ОП.10 Численные методы"));
        assertEquals(404, response.statusCode());
    }

    @Test
    void addSubjectThenTeacher() throws Exception {
        HttpResponse<String> response = post("/api/subjects",
                "{\"fgosName\": \"ОП.12 Базы данных\", \"otherName\": \"БД\"}");
        assertEquals(201, response.statusCode());
        assertTrue(get("/api/subjects").body().contains("ОП.12 Базы данных"));

        // Новый предмет сразу можно выбрать для преподавателя
        response = post("/api/teachers", "{\"fio\": \"Иванова А.Б.\", \"subject\": \"ОП.12 Базы данных\"}");
        assertEquals(201, response.statusCode());
    }

    @Test
    void emptySubjectNameIsError() throws Exception {
        assertEquals(400, post("/api/subjects", "{\"fgosName\": \"\", \"otherName\": \"БД\"}").statusCode());
    }

    @Test
    void duplicateSubjectIsError() throws Exception {
        assertEquals(400, post("/api/subjects",
                "{\"fgosName\": \"ОП.10 Численные методы\", \"otherName\": \"\"}").statusCode());
    }

    @Test
    void deleteSubjectWithTeacherIsError() throws Exception {
        // У Численных методов есть преподаватель, поэтому удалить нельзя
        HttpResponse<String> response = delete("/api/subjects?fgosName=" + encode("ОП.10 Численные методы"));
        assertEquals(400, response.statusCode());
    }

    @Test
    void deleteSubjectWithoutTeacher() throws Exception {
        String name = "ОП.04 Основы алгоритмизации и программирования";
        delete("/api/teachers?fio=" + encode("Юлин А.А.") + "&subject=" + encode(name));

        HttpResponse<String> response = delete("/api/subjects?fgosName=" + encode(name));
        assertEquals(200, response.statusCode());
        assertFalse(get("/api/subjects").body().contains(name));
    }

    @Test
    void addTeacher() throws Exception {
        HttpResponse<String> response = post("/api/teachers",
                "{\"fio\": \"Иванова А.Б.\", \"subject\": \"ОП.10 Численные методы\"}");
        assertEquals(201, response.statusCode());

        // Новый преподаватель появился в списке
        assertTrue(get("/api/teachers").body().contains("Иванова А.Б."));
    }

    @Test
    void emptyFioIsError() throws Exception {
        HttpResponse<String> response = post("/api/teachers",
                "{\"fio\": \"  \", \"subject\": \"ОП.10 Численные методы\"}");
        assertEquals(400, response.statusCode());
    }

    @Test
    void unknownSubjectIsError() throws Exception {
        HttpResponse<String> response = post("/api/teachers",
                "{\"fio\": \"Иванова А.Б.\", \"subject\": \"Химия\"}");
        assertEquals(400, response.statusCode());
    }

    @Test
    void duplicateIsError() throws Exception {
        HttpResponse<String> response = post("/api/teachers",
                "{\"fio\": \"Юлин А.А.\", \"subject\": \"ОП.04 Основы алгоритмизации и программирования\"}");
        assertEquals(400, response.statusCode());
    }
}
