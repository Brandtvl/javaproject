package ru.practice.journal.api;

import io.javalin.Javalin;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import ru.practice.journal.Main;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
        assertTrue(response.body().contains("ОП.10 Численные методы"));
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
