package cl.duoc.louaraya.ferias;

import cl.duoc.louaraya.common.FairEvent;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

@RestController
class FairController {
    private final JdbcClient database;

    FairController(JdbcClient database) {
        this.database = database;
    }

    @GetMapping("/fairs")
    List<FairEvent> fairs() {
        return database.sql("""
                SELECT id, name, event_date, location, latitude, longitude
                FROM fair_events ORDER BY event_date, id
                """).query((row, index) -> new FairEvent(row.getLong("id"), row.getString("name"),
                row.getObject("event_date", LocalDate.class).toString(), row.getString("location"),
                row.getDouble("latitude"), row.getDouble("longitude"))).list();
    }
}
