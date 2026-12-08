package cl.duoc.louaraya.taller;

import cl.duoc.louaraya.common.ApiFailure;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.cloud.client.loadbalancer.LoadBalanced;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.Duration;
import java.time.LocalDate;

@Component("pronostico")
class PronosticoClient {
    private final RestClient client;

    PronosticoClient(@LoadBalanced RestClient.Builder builder) {
        var requests = new SimpleClientHttpRequestFactory();
        requests.setConnectTimeout(Duration.ofMillis(700));
        requests.setReadTimeout(Duration.ofSeconds(7));
        client = builder.baseUrl("http://louaraya-pronostico").requestFactory(requests).build();
    }

    JsonNode daily(double latitude, double longitude, LocalDate start, LocalDate end) {
        try {
            JsonNode result = client.get().uri(uri -> uri.path("/v1/forecast")
                            .queryParam("latitude", latitude).queryParam("longitude", longitude)
                            .queryParam("start_date", start).queryParam("end_date", end).build())
                    .retrieve().body(JsonNode.class);
            if (result != null) return result;
        } catch (RestClientException | IllegalStateException failure) {
            throw unavailable();
        }
        throw unavailable();
    }

    private ApiFailure unavailable() {
        return new ApiFailure(HttpStatus.BAD_GATEWAY, "El pronóstico no está disponible.");
    }
}
