package cl.duoc.louaraya.taller;

import cl.duoc.louaraya.common.ApiFailure;
import cl.duoc.louaraya.common.FairEvent;
import cl.duoc.louaraya.common.Profile;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.List;
import java.util.Map;
import java.util.stream.StreamSupport;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "eureka.client.enabled=false",
        "spring.datasource.url=jdbc:h2:mem:taller_test;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.flyway.default-schema=public",
        "spring.flyway.schemas=public"
})
@AutoConfigureMockMvc
class TallerIntegrationTest {
    private static final String CLIENT = "Bearer client";
    private static final String OTHER = "Bearer other";
    private static final String ADMIN = "Bearer admin";
    private static final String CATALOG_MANAGER = "Bearer catalog";
    private static final String STOCK_MANAGER = "Bearer stock";
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @MockitoBean IdentityClient identities;
    @MockitoBean FeriasClient ferias;
    @MockitoBean PronosticoClient pronostico;
    @MockitoBean PushBroker push;

    @BeforeEach
    void sessions() {
        when(identities.requireProfile(CLIENT)).thenReturn(profile(1, Profile.Role.CLIENT, "WEDDINGS"));
        when(identities.requireProfile(OTHER)).thenReturn(profile(3, Profile.Role.CLIENT, null));
        when(identities.requireProfile(ADMIN)).thenReturn(profile(2, Profile.Role.ADMIN, null));
        when(identities.requireProfile(CATALOG_MANAGER)).thenReturn(profile(4, Profile.Role.CATALOG_MANAGER, null));
        when(identities.requireProfile(STOCK_MANAGER)).thenReturn(profile(5, Profile.Role.STOCK_MANAGER, null));
        when(identities.requireProfile(null)).thenThrow(ApiFailure.unauthorized());
    }

    @Test
    void snapshotIncludesTheFeriasAgendaAndReportsItsOutage() throws Exception {
        when(ferias.events()).thenReturn(List.of(new FairEvent(4, "Feria desde el servicio",
                "2026-12-12", "Santiago", -33.4, -70.6)));
        mvc.perform(get("/snapshot").header("Authorization", CLIENT))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.events[0].name").value("Feria desde el servicio"))
                .andExpect(jsonPath("$.fairAgendaUnavailable").value(false));

        when(ferias.events()).thenThrow(new ApiFailure(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,
                "La agenda de ferias no está disponible."));
        mvc.perform(get("/snapshot").header("Authorization", CLIENT))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.products").isNotEmpty())
                .andExpect(jsonPath("$.requests").isArray())
                .andExpect(jsonPath("$.events").isEmpty())
                .andExpect(jsonPath("$.fairAgendaUnavailable").value(true));
    }

    @Test
    void routesTheDateAndCoordinatesToPronostico() throws Exception {
        LocalDate day = LocalDate.of(2026, 11, 26);
        when(pronostico.daily(-33.4, -70.6, day, day))
                .thenReturn(json.readTree("{\"daily\":{\"temperature_2m_min\":[14.2]}}"));
        mvc.perform(get("/v1/forecast").param("latitude", "-33.4").param("longitude", "-70.6")
                        .param("start_date", day.toString()).param("end_date", day.toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.daily.temperature_2m_min[0]").value(14.2));
    }

    @Test
    void exposesPronosticoOutagesWithoutAffectingTheWorkshop() throws Exception {
        mvc.perform(get("/v1/forecast/health")).andExpect(status().isNoContent());

        doThrow(new ApiFailure(org.springframework.http.HttpStatus.BAD_GATEWAY, "El pronóstico no está disponible."))
                .when(pronostico).requireAvailable();
        mvc.perform(get("/v1/forecast/health")).andExpect(status().isBadGateway());
        mvc.perform(get("/products")).andExpect(status().isOk());
    }

    @Test
    void adminCanCreateReadUpdateAndDeactivateWhileClientCannotWrite() throws Exception {
        mvc.perform(get("/products")).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("Tapiz Aurora"));
        mvc.perform(get("/snapshot")).andExpect(status().isUnauthorized());
        perform(post("/products"), CLIENT, product("Pieza ajena")).andExpect(status().isForbidden());

        long id = createProduct("Pieza CRUD");
        mvc.perform(get("/products/{id}", id))
                .andExpect(status().isOk()).andExpect(jsonPath("$.price").value(15000));
        perform(patch("/products/{id}", id), ADMIN, Map.of("price", 17990))
                .andExpect(status().isOk()).andExpect(jsonPath("$.price").value(17990))
                .andExpect(jsonPath("$.name").value("Pieza CRUD"));
        mvc.perform(delete("/products/{id}", id).header("Authorization", ADMIN)).andExpect(status().isNoContent());
        mvc.perform(get("/products/{id}", id)).andExpect(status().isNotFound());
        mvc.perform(get("/products/{id}", id).header("Authorization", ADMIN))
                .andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false));
    }

    @Test
    void requestAndStockWritesAreIdempotentAndDeliveryRollsBackOnShortage() throws Exception {
        long product = createProduct("Pieza bodega");
        long request = createRequest(product, "request-stock", 2);
        assertThat(createRequest(product, "request-stock", 2)).isEqualTo(request);
        perform(post("/requests"), CLIENT, request(product, "request-stock", 3)).andExpect(status().isConflict());
        perform(post("/requests"), CLIENT, Map.of("productId", product, "intention", "PURCHASE",
                "displayedPrice", 111, "quantity", 1, "idempotencyKey", "outdated-price"))
                .andExpect(status().isConflict());
        mvc.perform(get("/requests/{id}", request).header("Authorization", OTHER)).andExpect(status().isNotFound());
        perform(patch("/requests/{id}/status", request), CLIENT, Map.of("status", "DELIVERED"))
                .andExpect(status().isForbidden());
        perform(patch("/requests/{id}/status", request), ADMIN, Map.of("status", "DELIVERED"))
                .andExpect(status().isConflict());
        mvc.perform(get("/requests/{id}", request).header("Authorization", CLIENT))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PENDING"));

        Map<String, Object> movement = Map.of("quantity", 4, "type", "ENTRY", "idempotencyKey", "entry-stock");
        long movementId = body(perform(post("/products/{id}/stock-movements", product), ADMIN, movement)
                .andExpect(status().isCreated()).andExpect(jsonPath("$.stockAfter").value(4)).andReturn()).path("id").asLong();
        perform(post("/products/{id}/stock-movements", product), ADMIN, movement)
                .andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(movementId));
        perform(patch("/requests/{id}/status", request), ADMIN, Map.of("status", "DELIVERED"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("DELIVERED"));
        perform(patch("/requests/{id}/status", request), ADMIN, Map.of("status", "CONFIRMED"))
                .andExpect(status().isOk());
        perform(patch("/requests/{id}/status", request), ADMIN, Map.of("status", "DELIVERED"))
                .andExpect(status().isOk());
        mvc.perform(get("/products/{id}", product)).andExpect(status().isOk()).andExpect(jsonPath("$.stock").value(2));
        mvc.perform(get("/requests/{id}", request).header("Authorization", CLIENT))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("DELIVERED"))
                .andExpect(jsonPath("$.total").value(30000));
        mvc.perform(post("/requests/{id}/cancel", request).header("Authorization", CLIENT))
                .andExpect(status().isConflict());
    }

    @Test
    void snapshotsSeparatePersonalDataAndCampaignsCreateTargetedNotices() throws Exception {
        perform(put("/favorites/products/1"), CLIENT, Map.of("selected", true)).andExpect(status().isNoContent());
        JsonNode collection = body(perform(post("/collections"), ADMIN,
                Map.of("name", "Colección de prueba", "productIds", new long[] {1, 2}))
                .andExpect(status().isCreated()).andReturn());
        long collectionId = collection.path("id").asLong();
        long campaignId = body(perform(post("/campaigns"), ADMIN,
                Map.of("name", "Campaña de prueba", "collectionId", collectionId, "startsOn", "2026-01-01",
                        "endsOn", "2030-12-31", "published", true, "targetCategory", "WEDDINGS"))
                .andExpect(status().isCreated()).andReturn()).path("id").asLong();
        JsonNode client = body(mvc.perform(get("/snapshot").header("Authorization", CLIENT))
                .andExpect(status().isOk()).andExpect(jsonPath("$.profile.id").value(1))
                .andExpect(jsonPath("$.favoriteIds[0]").value(1)).andReturn());
        long noticeId = 0;
        for (JsonNode notice : client.path("notices")) {
            if (notice.path("destination").asText().equals("campaign/" + campaignId)) {
                noticeId = notice.path("id").asLong();
            }
        }
        assertThat(noticeId).isPositive();
        mvc.perform(patch("/notices/{id}/read", noticeId).header("Authorization", OTHER))
                .andExpect(status().isNotFound());
        mvc.perform(patch("/notices/{id}/read", noticeId).header("Authorization", CLIENT))
                .andExpect(status().isNoContent());
        mvc.perform(get("/snapshot").header("Authorization", OTHER)).andExpect(status().isOk())
                .andExpect(jsonPath("$.profile.id").value(3)).andExpect(jsonPath("$.favoriteIds").isEmpty());
    }

    @Test
    void campaignReachesSavedCollectionOwnerAndPublisherFailureKeepsNotice() throws Exception {
        // Seed collection 1 contains no WEDDINGS products. Saving it directly qualifies the client.
        when(identities.requireProfile(CLIENT)).thenReturn(profile(1, Profile.Role.CLIENT, null));
        perform(put("/favorites/collections/1"), CLIENT, Map.of("selected", true)).andExpect(status().isNoContent());
        when(push.enabled()).thenReturn(true);
        when(push.publish(any(), anyLong())).thenReturn(503);
        String endpoint = "http://10.0.2.2:8090/upTARGET000001?up=1";
        String other = "http://10.0.2.2:8090/upOTHER0000001?up=1";
        Map<String, Object> subscription = Map.of("endpoint", endpoint, "publicKey", "target-key", "authSecret", "target-auth");
        Map<String, Object> otherSubscription = Map.of("endpoint", other, "publicKey", "other-key", "authSecret", "other-auth");

        perform(put("/push/devices/device-1"), ADMIN, subscription).andExpect(status().isForbidden());
        perform(put("/push/devices/device-1"), CLIENT, subscription).andExpect(status().isNoContent());
        mvc.perform(delete("/push/devices/device-1").header("Authorization", OTHER)).andExpect(status().isNoContent());
        perform(put("/push/devices/device-2"), OTHER, otherSubscription).andExpect(status().isNoContent());

        long campaign = body(perform(post("/campaigns"), ADMIN,
                Map.of("name", "Campaña push", "collectionId", 1, "startsOn", "2026-01-01",
                        "endsOn", "2030-12-31", "published", true, "targetCategory", "WEDDINGS"))
                .andExpect(status().isCreated()).andReturn()).path("id").asLong();
        JsonNode snapshot = body(mvc.perform(get("/snapshot").header("Authorization", CLIENT))
                .andExpect(status().isOk()).andReturn());
        long noticeId = 0;
        for (JsonNode notice : snapshot.path("notices")) {
            if (notice.path("destination").asText().equals("campaign/" + campaign)) {
                noticeId = notice.path("id").asLong();
            }
        }
        assertThat(noticeId).isPositive();
        mvc.perform(get("/snapshot").header("Authorization", OTHER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.notices[?(@.destination == 'campaign/" + campaign + "')]").isEmpty());
        verify(push, timeout(5_000).times(1)).publish(
                new PushBroker.Subscription(endpoint, "target-key", "target-auth"), noticeId);
        verify(push, timeout(5_000).times(1)).publish(any(), org.mockito.ArgumentMatchers.eq(noticeId));
        mvc.perform(delete("/push/devices/device-1").header("Authorization", CLIENT)).andExpect(status().isNoContent());
        mvc.perform(delete("/push/devices/device-2").header("Authorization", OTHER)).andExpect(status().isNoContent());
        perform(put("/favorites/collections/1"), CLIENT, Map.of("selected", false)).andExpect(status().isNoContent());
    }

    @Test
    void catalogManagerMaintainsProductsPhotosAndCollectionsWithoutStockOrCampaignAccess() throws Exception {
        long productId = body(perform(post("/products"), CATALOG_MANAGER, product("Tapiz del catálogo"))
                .andExpect(status().isCreated()).andReturn()).path("id").asLong();
        perform(patch("/products/{id}", productId), CATALOG_MANAGER, Map.of("price", 18000))
                .andExpect(status().isOk()).andExpect(jsonPath("$.price").value(18000));

        byte[] photo;
        try (var input = new ClassPathResource("demo-photos/tapiz_aurora.jpg").getInputStream()) {
            photo = input.readAllBytes();
        }
        mvc.perform(put("/products/{id}/photo", productId).header("Authorization", CATALOG_MANAGER)
                        .contentType(MediaType.IMAGE_JPEG).content(photo))
                .andExpect(status().isOk());

        long collectionId = createCollection(CATALOG_MANAGER, "Catálogo gestionado", List.of(productId));
        perform(patch("/collections/{id}", collectionId), CATALOG_MANAGER,
                Map.of("name", "Catálogo actualizado", "productIds", List.of(productId)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.name").value("Catálogo actualizado"));

        mvc.perform(delete("/products/{id}", productId).header("Authorization", CATALOG_MANAGER))
                .andExpect(status().isNoContent());
        mvc.perform(get("/products/{id}/photo", productId).header("Authorization", CATALOG_MANAGER))
                .andExpect(status().isOk()).andExpect(content().bytes(photo));
        mvc.perform(get("/products/{id}/photo", productId).header("Authorization", CLIENT))
                .andExpect(status().isNotFound());
        mvc.perform(get("/products/{id}", productId).header("Authorization", STOCK_MANAGER))
                .andExpect(status().isNotFound());

        mvc.perform(get("/stock-movements").header("Authorization", CATALOG_MANAGER)).andExpect(status().isForbidden());
        perform(post("/products/{id}/stock-movements", productId), CATALOG_MANAGER,
                Map.of("quantity", 1, "type", "ENTRY", "idempotencyKey", "stock-no-catalog"))
                .andExpect(status().isForbidden());
        perform(post("/campaigns"), CATALOG_MANAGER, Map.of("name", "Campaña no autorizada"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/requests").header("Authorization", CATALOG_MANAGER)).andExpect(status().isForbidden());
    }

    @Test
    void stockManagerOperatesLedgerButCannotEditCatalogOrFulfillRequests() throws Exception {
        long productId = createProduct("Pieza de inventario");
        long requestId = createRequest(productId, "purchase-stock-manager", 1);

        long movementId = body(perform(post("/products/{id}/stock-movements", productId), STOCK_MANAGER,
                Map.of("quantity", 3, "type", "ENTRY", "idempotencyKey", "entry-stock-manager"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.stockAfter").value(3))
                .andReturn()).path("id").asLong();
        mvc.perform(get("/stock-movements").header("Authorization", STOCK_MANAGER))
                .andExpect(status().isOk()).andExpect(jsonPath("$[?(@.id == " + movementId + ")]").isNotEmpty());
        mvc.perform(get("/snapshot").header("Authorization", STOCK_MANAGER))
                .andExpect(status().isOk()).andExpect(jsonPath("$.profile.role").value("STOCK_MANAGER"))
                .andExpect(jsonPath("$.stockMovements[?(@.id == " + movementId + ")]").isNotEmpty())
                .andExpect(jsonPath("$.requests").isEmpty()).andExpect(jsonPath("$.campaigns").isEmpty());
        mvc.perform(get("/snapshot").header("Authorization", CATALOG_MANAGER))
                .andExpect(status().isOk()).andExpect(jsonPath("$.stockMovements").isEmpty())
                .andExpect(jsonPath("$.requests").isEmpty());

        perform(post("/products"), STOCK_MANAGER, product("Pieza sin permiso")).andExpect(status().isForbidden());
        perform(patch("/products/{id}", productId), STOCK_MANAGER, Map.of("price", 10)).andExpect(status().isForbidden());
        mvc.perform(delete("/products/{id}", productId).header("Authorization", STOCK_MANAGER))
                .andExpect(status().isForbidden());
        perform(post("/collections"), STOCK_MANAGER, Map.of("name", "No permitida", "productIds", List.of()))
                .andExpect(status().isForbidden());
        mvc.perform(get("/campaigns").header("Authorization", STOCK_MANAGER)).andExpect(status().isForbidden());
        mvc.perform(get("/requests/{id}", requestId).header("Authorization", STOCK_MANAGER)).andExpect(status().isForbidden());
        perform(patch("/requests/{id}/status", requestId), STOCK_MANAGER, Map.of("status", "DELIVERED"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/requests/{id}", requestId).header("Authorization", CLIENT))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PENDING"));
    }

    @Test
    void collectionsKeepEmptyRowsAndSortMembersWithoutExposingInactiveProducts() throws Exception {
        long first = createProduct("Pieza primera del grupo");
        long archived = createProduct("Pieza archivada del grupo");
        long last = createProduct("Pieza última del grupo");
        long full = createCollection(ADMIN, "Colección con miembros", List.of(last, archived, first, first));
        long archivedOnly = createCollection(ADMIN, "Colección solo archivados", List.of(archived));
        long empty = createCollection(ADMIN, "Colección sin miembros", List.of());
        mvc.perform(delete("/products/{id}", archived).header("Authorization", ADMIN))
                .andExpect(status().isNoContent());

        JsonNode client = body(mvc.perform(get("/collections").header("Authorization", CLIENT))
                .andExpect(status().isOk()).andReturn());
        assertThat(ids(client)).isSorted();
        assertThat(memberIds(client, full)).containsExactly(first, last);
        assertThat(memberIds(client, archivedOnly)).isEmpty();
        assertThat(memberIds(client, empty)).isEmpty();

        for (String token : List.of(ADMIN, CATALOG_MANAGER)) {
            JsonNode managers = body(mvc.perform(get("/collections").header("Authorization", token))
                    .andExpect(status().isOk()).andReturn());
            assertThat(ids(managers)).isSorted();
            assertThat(memberIds(managers, full)).containsExactly(first, archived, last);
            assertThat(memberIds(managers, archivedOnly)).containsExactly(archived);
            assertThat(memberIds(managers, empty)).isEmpty();
        }
    }

    private long createCollection(String actor, String name, List<Long> productIds) throws Exception {
        return body(perform(post("/collections"), actor, Map.of("name", name, "productIds", productIds))
                .andExpect(status().isCreated()).andReturn()).path("id").asLong();
    }

    private static List<Long> ids(JsonNode array) {
        return StreamSupport.stream(array.spliterator(), false).map(item -> item.path("id").asLong()).toList();
    }

    private static List<Long> memberIds(JsonNode collections, long collectionId) {
        JsonNode collection = StreamSupport.stream(collections.spliterator(), false)
                .filter(item -> item.path("id").asLong() == collectionId).findFirst().orElseThrow();
        return StreamSupport.stream(collection.path("productIds").spliterator(), false)
                .map(JsonNode::asLong).toList();
    }

    private long createProduct(String name) throws Exception {
        return body(perform(post("/products"), ADMIN, product(name)).andExpect(status().isCreated())
                .andReturn()).path("id").asLong();
    }

    private long createRequest(long product, String key, int quantity) throws Exception {
        return body(perform(post("/requests"), CLIENT, request(product, key, quantity))
                .andExpect(status().isCreated()).andReturn()).path("id").asLong();
    }

    private static Map<String, Object> product(String name) {
        return Map.of("name", name, "price", 15000, "widthCm", 40, "lengthCm", 50, "material", "Algodón",
                "campaignCategory", "WEDDINGS");
    }

    private static Map<String, Object> request(long product, String key, int quantity) {
        return Map.of("productId", product, "intention", "PURCHASE", "displayedPrice", 15000,
                "quantity", quantity, "idempotencyKey", key);
    }

    private ResultActions perform(MockHttpServletRequestBuilder request, String auth, Map<String, Object> input)
            throws Exception {
        return mvc.perform(request.header("Authorization", auth)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(input)));
    }

    private JsonNode body(MvcResult result) throws Exception {
        return json.readTree(result.getResponse().getContentAsString());
    }

    private static Profile profile(long id, Profile.Role role, String category) {
        return new Profile(id, "Cuenta " + id, "cuenta" + id, role, 0, "", true, category);
    }
}
