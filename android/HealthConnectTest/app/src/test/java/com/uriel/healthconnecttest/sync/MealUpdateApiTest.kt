package com.uriel.healthconnecttest.sync

import com.sun.net.httpserver.HttpServer
import com.uriel.healthconnecttest.data.ServerSettings
import java.net.InetSocketAddress
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class MealUpdateApiTest {
    private val edit = MealNutritionEdit(650.5, 42.25, 70.0, 20.0, null, 3.0, null)
    @Test fun patchesOnlyTheRequestedMealUsingTheAccountSession() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        var method = ""; var path = ""; var cookie = ""; var body = ""
        server.createContext("/") { exchange ->
            method = exchange.requestMethod; path = exchange.requestURI.path
            cookie = exchange.requestHeaders.getFirst("Cookie").orEmpty()
            body = exchange.requestBody.bufferedReader().readText()
            val response = edit.toJson().put("id", 123).put("title", "Rice").put("mealType", "lunch")
                .put("eatenAt", "2026-12-10T12:00:00Z").toString().toByteArray()
            exchange.sendResponseHeaders(200, response.size.toLong()); exchange.responseBody.use { it.write(response) }
        }
        server.start()
        try {
            val settings = ServerSettings(serverBaseUrl = "http://127.0.0.1:${server.address.port}",
                readToken = "session=test-only", allowInsecureHttpForLan = true)
            val meal = HealthSyncApiClient().updateMeal(settings, 123, edit)
            assertEquals("PATCH", method); assertEquals("/api/v1/nutrition/meals/123", path)
            assertEquals("session=test-only", cookie)
            assertEquals(42.25, JSONObject(body).getDouble("proteinG"), 0.0)
            assertEquals(123L, meal.serverId)
        } finally { server.stop(0) }
    }
    @Test fun authorizationFailuresDoNotReturnAnUpdatedMeal() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange -> exchange.sendResponseHeaders(403, -1); exchange.close() }
        server.start()
        try {
            val settings = ServerSettings(serverBaseUrl = "http://127.0.0.1:${server.address.port}",
                readToken = "session=test-only", allowInsecureHttpForLan = true)
            val result = runCatching { HealthSyncApiClient().updateMeal(settings, 123, edit) }
            assertTrue(result.isFailure)
            assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("Sign in"))
        } finally { server.stop(0) }
    }
}
