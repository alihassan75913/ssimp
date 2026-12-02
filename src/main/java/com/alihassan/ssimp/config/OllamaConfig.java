package com.alihassan.ssimp.config;

import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
public class OllamaConfig {

    @Bean("ollamaRestClient")
    public RestClient ollamaRestClient(
            @Value("${ssimp.ai.timeout-seconds:${SSIMP_AI_TIMEOUT_SECONDS:60}}") int timeoutSeconds) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(3))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(Duration.ofSeconds(Math.max(1, Math.min(timeoutSeconds, 120))));
        return RestClient.builder()
                .baseUrl("http://127.0.0.1:11434")
                .requestFactory(requestFactory)
                .build();
    }
}
