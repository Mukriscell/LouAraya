package cl.duoc.louaraya.taller;

import cl.duoc.louaraya.common.ApiFailure;
import cl.duoc.louaraya.common.FairEvent;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.Duration;
import java.util.List;

@Component("ferias")
class FeriasClient implements HealthIndicator {
    private final RestClient client;

    FeriasClient(RestClient.Builder builder, @Value("${louaraya.ferias-url}") String address) {
        var requests = new SimpleClientHttpRequestFactory();
        requests.setConnectTimeout(Duration.ofMillis(700));
        requests.setReadTimeout(Duration.ofMillis(1200));
        client = builder.baseUrl(address).requestFactory(requests).build();
    }

    List<FairEvent> events() {
        try {
            FairEvent[] events = client.get().uri("/fairs").retrieve().body(FairEvent[].class);
            if (events != null) return List.of(events);
        } catch (RestClientException unavailable) {
            throw unavailable();
        }
        throw unavailable();
    }

    @Override
    public Health health() {
        try {
            ServiceHealth service = client.get().uri("/actuator/health").retrieve().body(ServiceHealth.class);
            if (service != null && "UP".equals(service.status())) return Health.up().build();
        } catch (RestClientException unavailable) {
            return Health.down().build();
        }
        return Health.down().build();
    }

    private ApiFailure unavailable() {
        return new ApiFailure(HttpStatus.SERVICE_UNAVAILABLE, "La agenda de ferias no está disponible.");
    }

    private record ServiceHealth(String status) {}
}
