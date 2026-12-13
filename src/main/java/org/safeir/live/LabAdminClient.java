package org.safeir.live;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.beans.factory.annotation.Value;

@org.springframework.stereotype.Component
@ConditionalOnProperty(name = "safeir.lab.enabled", havingValue = "true")
final class LabAdminClient {
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    private final ObjectMapper mapper;
    private final String token;

    LabAdminClient(@Value("${safeir.lab.token}") String token, ObjectMapper mapper) {
        this.token = token;
        this.mapper = mapper;
    }

    HttpResponse<String> fault(String service, String mode, int delayMs) throws Exception {
        String body = mapper.writeValueAsString(Map.of("mode", mode, "delayMs", delayMs));
        var request = HttpRequest.newBuilder(URI.create(LabTargets.host(service) + "/lab/admin/fault"))
            .timeout(Duration.ofSeconds(5)).header("Content-Type", "application/json")
            .header("X-Lab-Token", token).POST(HttpRequest.BodyPublishers.ofString(body)).build();
        return http.send(request, HttpResponse.BodyHandlers.ofString());
    }
}
