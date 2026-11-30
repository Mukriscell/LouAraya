CREATE TABLE fair_events (
    id BIGINT PRIMARY KEY,
    name VARCHAR(120) NOT NULL,
    event_date DATE NOT NULL,
    location VARCHAR(160) NOT NULL,
    latitude DOUBLE PRECISION NOT NULL CHECK (latitude BETWEEN -90 AND 90),
    longitude DOUBLE PRECISION NOT NULL CHECK (longitude BETWEEN -180 AND 180)
);

INSERT INTO fair_events (id, name, event_date, location, latitude, longitude) VALUES
    (1, 'Feria Textil de Primavera', DATE '2026-11-14', 'Parque Bicentenario, Santiago', -33.401, -70.601),
    (2, 'Showroom Lou Araya', DATE '2026-11-21', 'Barrio Italia, Santiago', -33.447, -70.625),
    (3, 'Encuentro de Diseño', DATE '2026-12-05', 'Centro de Santiago', -33.437, -70.650);
