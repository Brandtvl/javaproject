
package ru.practice.journal.api;

import io.javalin.Javalin;
import org.junit.jupiter.api.Test;
import ru.practice.journal.Main;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;

class NotFoundTest {

    @Test
    void unknownPathReturns404() throws Exception {
        Javalin app = Main.createApp();
        app.start(0);

        try {
            String url = "http://localhost:" + app.port() + "/api/nothing";

            HttpRequest request = HttpRequest.newBuilder(
                    URI.create(url)
            ).build();

            HttpResponse<String> response = HttpClient.newHttpClient()
                    .send(request, HttpResponse.BodyHandlers.ofString());

            assertEquals(404, response.statusCode());

        } finally {
            app.stop();
        }
    }
}
