package ru.practice.journal.api;

import io.javalin.http.Context;

import java.util.Map;

public class HealthController {

    // GET /api/health — проверка, что сервер живой
    public static void health(Context ctx) {
        ctx.json(Map.of("status", "ok"));
    }
}
