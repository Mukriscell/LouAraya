package cl.duoc.louaraya.taller;

import cl.duoc.louaraya.common.ApiFailure;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.cloud.client.loadbalancer.LoadBalanced;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.Duration;
import java.time.LocalDate;

@Component("pronostico")
class PronosticoClient implements HealthIndicator {
    private final RestClient client;
    private final RestClient healthClient;

    PronosticoClient(@LoadBalanced RestClient.Builder builder) {
        var requests = new SimpleClientHttpRequestFactory();
        requests.setConnectTimeout(Duration.ofMillis(700));
        requests.setReadTimeout(Duration.ofSeconds(7));
        client = builder.clone().baseUrl("http://louaraya-pronostico").requestFactory(requests).build();

        var probes = new SimpleClientHttpRequestFactory();
        probes.setConnectTimeout(Duration.ofMillis(450));
        probes.setReadTimeout(Duration.ofMillis(650));
        healthClient = builder.baseUrl("http://louaraya-pronostico").requestFactory(probes).build();
    }

    JsonNode daily(double latitude, double longitude, LocalDate start, LocalDate end) {
        try {
            JsonNode result = client.get().uri(uri -> uri.path("/v1/forecast")
                            .queryParam("latitude", latitude).queryParam("longitude", longitude)
                            .queryParam("start_date", start).queryParam("end_date", end).build())
                    .retrieve().body(JsonNode.class);
            if (result != null) return result;
        } catch (RestClientException failure) {
            throw unavailable();
        }
        throw unavailable();
    }

    @Override
    public Health health() {
        try {
            JsonNode response = healthClient.get().uri("/actuator/health").retrieve().body(JsonNode.class);
            if (response != null && "UP".equals(response.path("status").asText())) return Health.up().build();
        } catch (RestClientException failure) {
            return Health.down().build();
        }
        return Health.down().build();
    }

    private ApiFailure unavailable() {
        return new ApiFailure(HttpStatus.BAD_GATEWAY, "El pronóstico no está disponible.");
    }
}
