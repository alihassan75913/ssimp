package com.alihassan.ssimp;

import static org.assertj.core.api.Assertions.assertThat;

import com.alihassan.ssimp.config.OllamaConfig;
import com.alihassan.ssimp.service.OllamaClient;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class OllamaTransportTest {

    @Test
    void slowResponseBodyIsBoundedByTheConfiguredTimeout() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var executor = Executors.newSingleThreadExecutor();
        server.setExecutor(executor);
        server.createContext("/api/chat", exchange -> {
            exchange.getRequestBody().readAllBytes();
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, 0);
            exchange.getResponseBody().write(" ".getBytes(StandardCharsets.UTF_8));
            exchange.getResponseBody().flush();
            try {
                Thread.sleep(3000);
                exchange.getResponseBody().write("{}".getBytes(StandardCharsets.UTF_8));
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            } finally {
                exchange.close();
            }
        });
        server.start();
        try {
            var restClient = new OllamaConfig().ollamaRestClient(1).mutate()
                    .baseUrl("http://127.0.0.1:" + server.getAddress().getPort()).build();
            OllamaClient client = new OllamaClient(restClient, JsonMapper.builder().build(), true);
            long started = System.nanoTime();
            var reply = client.generate("Printer", "Printer issue", "The printer is offline.", List.of());
            long elapsedMillis = (System.nanoTime() - started) / 1000000;
            assertThat(reply.steps()).isEmpty();
            assertThat(elapsedMillis).isLessThan(2500);
        } finally {
            server.stop(0);
            executor.shutdownNow();
        }
    }
}
