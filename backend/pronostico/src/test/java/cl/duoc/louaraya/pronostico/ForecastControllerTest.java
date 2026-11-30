package cl.duoc.louaraya.pronostico;

import cl.duoc.louaraya.common.ApiFailure;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.RestClient;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

class ForecastControllerTest {
    @Test
    void requestsOnlyTheNeededDailyFieldsAndRejectsInvalidCoordinates() throws Exception {
        var capturedQuery = new AtomicReference<String>();
        var upstream = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        upstream.createContext("/v1/forecast", exchange -> {
            capturedQuery.set(exchange.getRequestURI().getQuery());
            byte[] response = "{\"daily\":{\"time\":[\"2026-11-26\"],\"temperature_2m_min\":[14.2]}}"
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, response.length);
            try (var output = exchange.getResponseBody()) {
                output.write(response);
            }
        });
        upstream.start();
        try {
            var controller = new ForecastController(RestClient.builder(), "http://127.0.0.1:" + upstream.getAddress().getPort());
            LocalDate day = LocalDate.of(2026, 11, 26);
            var forecast = controller.daily(-33.4, -70.6, day, day);
            assertThat(forecast.at("/daily/temperature_2m_min/0").asDouble()).isEqualTo(14.2);
            assertThat(capturedQuery.get()).contains("latitude=-33.4", "longitude=-70.6", "start_date=2026-11-26",
                    "end_date=2026-11-26", "timezone=America/Santiago", "precipitation_probability_max");
            assertThatExceptionOfType(ApiFailure.class)
                    .isThrownBy(() -> controller.daily(Double.NaN, -70.6, day, day))
                    .satisfies(error -> assertThat(error.status()).isEqualTo(HttpStatus.BAD_REQUEST));
        } finally {
            upstream.stop(0);
        }
    }
}
