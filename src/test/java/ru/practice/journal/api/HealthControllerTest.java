package ru.practice.journal.api;

import io.javalin.Javalin;
import org.junit.jupiter.api.Test;
import ru.practice.journal.Main;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HealthControllerTest {

    @Test
    void healthReturnsOk() throws Exception {
        Javalin app = Main.createApp();
        app.start(0); // 0 = любой свободный порт
        try {
            String url = "http://localhost:" + app.port() + "/api/health";
            HttpRequest request = HttpRequest.newBuilder(URI.create(url)).build();
            HttpResponse<String> response = HttpClient.newHttpClient()
                    .send(request, HttpResponse.BodyHandlers.ofString());

            assertEquals(200, response.statusCode());
            assertTrue(response.body().contains("\"status\":\"ok\""));
        } finally {
            app.stop();
        }
    }
}
