package cl.duoc.louaraya.pronostico;

import cl.duoc.louaraya.common.ApiFailure;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.Duration;
import java.time.LocalDate;

@RestController
class ForecastController {
    private final RestClient weather;

    ForecastController(RestClient.Builder builder, @Value("${louaraya.weather-url}") String address) {
        var requests = new SimpleClientHttpRequestFactory();
        requests.setConnectTimeout(Duration.ofSeconds(2));
        requests.setReadTimeout(Duration.ofSeconds(4));
        weather = builder.baseUrl(address).requestFactory(requests).build();
    }

    @GetMapping("/v1/forecast")
    JsonNode daily(@RequestParam double latitude, @RequestParam double longitude,
                   @RequestParam("start_date") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
                   @RequestParam("end_date") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end) {
        if (!Double.isFinite(latitude) || latitude < -90 || latitude > 90 ||
                !Double.isFinite(longitude) || longitude < -180 || longitude > 180 || !start.equals(end)) {
            throw ApiFailure.badRequest("Indica coordenadas válidas y una fecha de pronóstico.");
        }
        try {
            JsonNode result = weather.get().uri(uri -> uri.path("/v1/forecast")
                            .queryParam("latitude", latitude).queryParam("longitude", longitude)
                            .queryParam("start_date", start).queryParam("end_date", end)
                            .queryParam("daily", "temperature_2m_min,temperature_2m_max,precipitation_probability_max")
                            .queryParam("timezone", "America/Santiago").queryParam("temperature_unit", "celsius").build())
                    .retrieve().body(JsonNode.class);
            if (result != null && result.isObject()) return result;
        } catch (RestClientException failure) {
            throw unavailable();
        }
        throw unavailable();
    }

    private ApiFailure unavailable() {
        return new ApiFailure(HttpStatus.BAD_GATEWAY, "Open-Meteo no está disponible.");
    }
}
