package cl.duoc.louaraya.taller;

import cl.duoc.louaraya.common.ApiFailure;
import cl.duoc.louaraya.common.FairEvent;
import org.springframework.cloud.client.loadbalancer.LoadBalanced;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.Duration;
import java.util.List;

@Component("ferias")
class FeriasClient {
    private final RestClient client;

    FeriasClient(@LoadBalanced RestClient.Builder builder) {
        var requests = new SimpleClientHttpRequestFactory();
        requests.setConnectTimeout(Duration.ofMillis(700));
        requests.setReadTimeout(Duration.ofMillis(1200));
        client = builder.baseUrl("http://louaraya-ferias").requestFactory(requests).build();
    }

    List<FairEvent> events() {
        try {
            FairEvent[] events = client.get().uri("/fairs").retrieve().body(FairEvent[].class);
            if (events != null) return List.of(events);
        } catch (RestClientException | IllegalStateException unavailable) {
            throw unavailable();
        }
        throw unavailable();
    }

    private ApiFailure unavailable() {
        return new ApiFailure(HttpStatus.SERVICE_UNAVAILABLE, "La agenda de ferias no está disponible.");
    }
}
