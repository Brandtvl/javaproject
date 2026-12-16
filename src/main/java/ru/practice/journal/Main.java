package ru.practice.journal;

import io.javalin.Javalin;
import ru.practice.journal.api.HealthController;

public class Main {

    public static final int PORT = 7070;

    public static void main(String[] args) {
        Javalin app = createApp();
        app.start(PORT);
        System.out.println("Сервер запущен: http://localhost:" + PORT);
    }

    // Отдельный метод, чтобы в тестах можно было запустить сервер на свободном порту
    public static Javalin createApp() {
        Javalin app = Javalin.create(config -> {
            // Файлы фронта лежат в src/main/resources/public
            config.staticFiles.add("/public");
        });

        app.get("/api/health", HealthController::health);

        return app;
    }
}
